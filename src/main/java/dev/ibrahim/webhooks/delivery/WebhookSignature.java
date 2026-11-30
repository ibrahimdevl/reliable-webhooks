package dev.ibrahim.webhooks.delivery;

public record WebhookSignature(
        String timestamp,
        String value
) {
}
