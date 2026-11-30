package dev.ibrahim.webhooks.delivery;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

@Component
public class WebhookHttpClient {

    private final HttpClient httpClient;
    private final DeliveryProperties properties;

    public WebhookHttpClient(HttpClient httpClient, DeliveryProperties properties) {
        this.httpClient = httpClient;
        this.properties = properties;
    }

    public WebhookHttpResult send(
            URI target,
            byte[] body,
            ClaimedWebhookEvent claim,
            WebhookSignature signature
    ) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(target)
                .timeout(properties.getResponseTimeout())
                .header("Content-Type", "application/json")
                .header("User-Agent", "reliable-webhooks/0.1")
                .header("X-Webhook-Id", claim.eventId().toString())
                .header("X-Webhook-Event", claim.eventType())
                .header("X-Webhook-Timestamp", signature.timestamp())
                .header("X-Webhook-Signature", signature.value())
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        HttpResponse<Void> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.discarding()
        );

        int statusCode = response.statusCode();
        boolean successful = statusCode >= 200 && statusCode < 300;
        boolean retryable = statusCode == 408 || statusCode == 429 || statusCode >= 500;
        return new WebhookHttpResult(statusCode, successful, retryable);
    }
}
