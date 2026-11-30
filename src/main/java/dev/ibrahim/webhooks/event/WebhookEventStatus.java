package dev.ibrahim.webhooks.event;

public enum WebhookEventStatus {
    PENDING,
    PROCESSING,
    RETRY_SCHEDULED,
    DELIVERED,
    FAILED
}
