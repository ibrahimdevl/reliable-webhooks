package dev.ibrahim.webhooks.event;

import dev.ibrahim.webhooks.endpoint.WebhookEndpointService;
import dev.ibrahim.webhooks.event.dto.PublishWebhookEventRequest;
import dev.ibrahim.webhooks.event.dto.WebhookEventResponse;
import dev.ibrahim.webhooks.shared.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
public class WebhookEventService {

    private static final int MAXIMUM_IDEMPOTENCY_KEY_BYTES = 255;

    private final WebhookEventRepository repository;
    private final WebhookEndpointService endpointService;
    private final EventRequestFingerprint fingerprint;
    private final IdempotentEventStore eventStore;

    public WebhookEventService(
            WebhookEventRepository repository,
            WebhookEndpointService endpointService,
            EventRequestFingerprint fingerprint,
            IdempotentEventStore eventStore
    ) {
        this.repository = repository;
        this.endpointService = endpointService;
        this.fingerprint = fingerprint;
        this.eventStore = eventStore;
    }

    @Transactional
    public EventPublishResult publish(
            UUID projectId,
            String idempotencyKey,
            PublishWebhookEventRequest request
    ) {
        validateIdempotencyKey(idempotencyKey);
        endpointService.requireActive(projectId, request.endpointId());
        byte[] requestFingerprint = fingerprint.calculate(
                request.endpointId(),
                request.eventType(),
                request.payload()
        );
        return eventStore.publish(projectId, idempotencyKey, requestFingerprint, request);
    }

    @Transactional(readOnly = true)
    public WebhookEventResponse get(UUID projectId, UUID eventId) {
        return repository.findByIdAndProjectId(eventId, projectId)
                .map(WebhookEventResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook event", eventId));
    }

    private void validateIdempotencyKey(String value) {
        if (value == null
                || value.isBlank()
                || value.length() > 255
                || value.getBytes(StandardCharsets.UTF_8).length > MAXIMUM_IDEMPOTENCY_KEY_BYTES
                || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(
                    "Idempotency-Key must contain 1 to 255 bytes without control characters"
            );
        }
    }
}
