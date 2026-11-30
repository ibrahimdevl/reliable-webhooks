package dev.ibrahim.webhooks.event.dto;

import dev.ibrahim.webhooks.event.WebhookEvent;
import dev.ibrahim.webhooks.event.WebhookEventStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record WebhookEventResponse(
        UUID id,
        UUID endpointId,
        String eventType,
        Map<String, Object> payload,
        WebhookEventStatus status,
        int attemptCount,
        Instant nextAttemptAt,
        Instant deliveredAt,
        String lastError,
        Instant createdAt
) {
    public static WebhookEventResponse from(WebhookEvent event) {
        return new WebhookEventResponse(
                event.getId(),
                event.getEndpointId(),
                event.getEventType(),
                event.getPayload(),
                event.getStatus(),
                event.getAttemptCount(),
                event.getNextAttemptAt(),
                event.getDeliveredAt(),
                event.getLastError(),
                event.getCreatedAt()
        );
    }
}
