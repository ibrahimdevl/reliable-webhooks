#!/usr/bin/env python3
import base64
import hashlib
import hmac
import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

_LOCK = threading.Lock()
_SECRET = None
_LAST_DELIVERY = {"received": False, "verified": False, "eventId": None}
_MAX_BODY_BYTES = 1_048_576
_MAX_TIMESTAMP_SKEW_SECONDS = 300


def _decode_secret(secret):
    padding = "=" * (-len(secret) % 4)
    return base64.urlsafe_b64decode(secret + padding)


def _json(handler, status, value):
    body = json.dumps(value, separators=(",", ":")).encode("utf-8")
    handler.send_response(status)
    handler.send_header("Content-Type", "application/json")
    handler.send_header("Content-Length", str(len(body)))
    handler.end_headers()
    handler.wfile.write(body)


class ReceiverHandler(BaseHTTPRequestHandler):
    server_version = "ReliableWebhooksDemoReceiver/1.0"

    def do_GET(self):
        if self.path == "/health":
            _json(self, 200, {"status": "UP"})
            return
        if self.path == "/status":
            with _LOCK:
                status = dict(_LAST_DELIVERY)
            _json(self, 200, status)
            return
        _json(self, 404, {"error": "not_found"})

    def do_POST(self):
        if self.path == "/configure":
            self._configure()
            return
        if self.path == "/webhooks":
            self._receive_webhook()
            return
        _json(self, 404, {"error": "not_found"})

    def _configure(self):
        body = self._read_body()
        if body is None:
            return
        try:
            value = json.loads(body)
            secret = value["signingSecret"]
            if not isinstance(secret, str) or len(secret) < 32:
                raise ValueError()
            _decode_secret(secret)
        except (KeyError, TypeError, ValueError, json.JSONDecodeError):
            _json(self, 400, {"error": "invalid_configuration"})
            return
        global _SECRET
        with _LOCK:
            _SECRET = secret
            _LAST_DELIVERY.update(received=False, verified=False, eventId=None)
        self.send_response(204)
        self.end_headers()

    def _receive_webhook(self):
        body = self._read_body()
        if body is None:
            return
        timestamp = self.headers.get("X-Webhook-Timestamp", "")
        signature = self.headers.get("X-Webhook-Signature", "")
        event_id = self.headers.get("X-Webhook-Id")
        with _LOCK:
            secret = _SECRET
        verified = self._verify(secret, timestamp, signature, body)
        with _LOCK:
            _LAST_DELIVERY.update(received=True, verified=verified, eventId=event_id)
        if not verified:
            _json(self, 401, {"error": "invalid_signature"})
            return
        print(f"verified webhook event_id={event_id}", flush=True)
        self.send_response(204)
        self.end_headers()

    def _verify(self, secret, timestamp, signature, body):
        if secret is None or not signature.startswith("sha256="):
            return False
        try:
            timestamp_value = int(timestamp)
            if abs(int(time.time()) - timestamp_value) > _MAX_TIMESTAMP_SKEW_SECONDS:
                return False
            key = base64.urlsafe_b64decode(secret + "==")
        except (ValueError, TypeError):
            return False
        digest = hmac.new(key, timestamp.encode("utf-8") + b"." + body, hashlib.sha256).hexdigest()
        return hmac.compare_digest("sha256=" + digest, signature)

    def _read_body(self):
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length < 0 or length > _MAX_BODY_BYTES:
            _json(self, 413, {"error": "payload_too_large"})
            return None
        return self.rfile.read(length)

    def log_message(self, format_string, *args):
        return


if __name__ == "__main__":
    server = ThreadingHTTPServer(("0.0.0.0", 8090), ReceiverHandler)
    print("demo receiver listening on port 8090", flush=True)
    server.serve_forever()
