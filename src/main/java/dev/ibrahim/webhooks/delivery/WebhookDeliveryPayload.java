package dev.ibrahim.webhooks.delivery;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record WebhookDeliveryPayload(
        UUID id,
        String type,
        Instant createdAt,
        JsonNode data
) {
}
