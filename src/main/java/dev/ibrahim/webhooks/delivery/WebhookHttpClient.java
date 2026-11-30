package dev.ibrahim.webhooks.delivery;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.URI;

@Component
public class WebhookHttpClient {

    private final RestClient restClient;

    public WebhookHttpClient(RestClient webhookRestClient) {
        this.restClient = webhookRestClient;
    }

    public WebhookHttpResult send(
            URI target,
            byte[] body,
            ClaimedWebhookEvent claim,
            WebhookSignature signature
    ) throws IOException, InterruptedException {
        try {
            return restClient.post()
                    .uri(target)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("User-Agent", "reliable-webhooks/0.1")
                    .header("X-Webhook-Id", claim.eventId().toString())
                    .header("X-Webhook-Event", claim.eventType())
                    .header("X-Webhook-Timestamp", signature.timestamp())
                    .header("X-Webhook-Signature", signature.value())
                    .body(body)
                    .exchange((request, response) -> {
                        int statusCode = response.getStatusCode().value();
                        boolean successful = statusCode >= 200 && statusCode < 300;
                        boolean retryable = statusCode == 408 || statusCode == 429 || statusCode >= 500;
                        return new WebhookHttpResult(statusCode, successful, retryable);
                    });
        } catch (ResourceAccessException exception) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Webhook HTTP request was interrupted");
            }
            throw new IOException("Webhook HTTP transport failed", exception);
        }
    }
}
