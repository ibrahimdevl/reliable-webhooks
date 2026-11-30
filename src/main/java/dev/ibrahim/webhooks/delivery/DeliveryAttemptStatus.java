package dev.ibrahim.webhooks.delivery;

public enum DeliveryAttemptStatus {
    IN_PROGRESS,
    SUCCEEDED,
    RETRY_SCHEDULED,
    FAILED,
    ABANDONED
}
