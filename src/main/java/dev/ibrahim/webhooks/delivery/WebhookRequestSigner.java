package dev.ibrahim.webhooks.delivery;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Component
public class WebhookRequestSigner {

    public WebhookSignature sign(byte[] body, String encodedSecret, Instant now) {
        String timestamp = Long.toString(now.getEpochSecond());
        try {
            byte[] key = Base64.getUrlDecoder().decode(encodedSecret);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '.');
            byte[] digest = mac.doFinal(body);
            return new WebhookSignature(timestamp, "sha256=" + HexFormat.of().formatHex(digest));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not sign webhook request", exception);
        }
    }
}
