package dev.ibrahim.webhooks.event;

import dev.ibrahim.webhooks.event.dto.WebhookEventResponse;

public record EventPublishResult(
        WebhookEventResponse event,
        boolean replayed
) {
}
