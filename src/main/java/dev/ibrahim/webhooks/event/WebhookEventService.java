package dev.ibrahim.webhooks.event;

import dev.ibrahim.webhooks.endpoint.WebhookEndpointService;
import dev.ibrahim.webhooks.event.dto.PublishWebhookEventRequest;
import dev.ibrahim.webhooks.event.dto.WebhookEventResponse;
import dev.ibrahim.webhooks.shared.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class WebhookEventService {

    private final WebhookEventRepository repository;
    private final WebhookEndpointService endpointService;

    public WebhookEventService(WebhookEventRepository repository, WebhookEndpointService endpointService) {
        this.repository = repository;
        this.endpointService = endpointService;
    }

    @Transactional
    public WebhookEventResponse publish(PublishWebhookEventRequest request) {
        endpointService.requireActive(request.endpointId());
        WebhookEvent event = WebhookEvent.create(
                request.endpointId(),
                request.eventType(),
                request.payload()
        );
        return WebhookEventResponse.from(repository.save(event));
    }

    @Transactional(readOnly = true)
    public WebhookEventResponse get(UUID eventId) {
        return repository.findById(eventId)
                .map(WebhookEventResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook event", eventId));
    }
}
