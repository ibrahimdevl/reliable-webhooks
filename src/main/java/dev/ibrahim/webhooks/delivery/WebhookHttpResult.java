package dev.ibrahim.webhooks.delivery;

public record WebhookHttpResult(
        int statusCode,
        boolean successful,
        boolean retryable
) {
}
