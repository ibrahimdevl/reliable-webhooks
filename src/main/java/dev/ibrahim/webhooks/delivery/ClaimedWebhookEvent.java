package dev.ibrahim.webhooks.delivery;

import java.time.Instant;
import java.util.UUID;

public record ClaimedWebhookEvent(
        UUID eventId,
        UUID endpointId,
        String eventType,
        String payloadJson,
        Instant eventCreatedAt,
        int attemptNumber,
        UUID claimToken,
        String targetUrl,
        String signingSecret,
        boolean endpointActive
) {
}
