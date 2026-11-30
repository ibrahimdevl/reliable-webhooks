package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.delivery.dto.DeliveryAttemptResponse;
import dev.ibrahim.webhooks.event.WebhookEventRepository;
import dev.ibrahim.webhooks.shared.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class DeliveryAttemptService {

    private final DeliveryAttemptRepository attemptRepository;
    private final WebhookEventRepository eventRepository;

    public DeliveryAttemptService(
            DeliveryAttemptRepository attemptRepository,
            WebhookEventRepository eventRepository
    ) {
        this.attemptRepository = attemptRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional(readOnly = true)
    public List<DeliveryAttemptResponse> getForEvent(UUID projectId, UUID eventId) {
        if (!eventRepository.existsByIdAndProjectId(eventId, projectId)) {
            throw new ResourceNotFoundException("Webhook event", eventId);
        }
        return attemptRepository.findForProjectEvent(projectId, eventId).stream()
                .map(DeliveryAttemptResponse::from)
                .toList();
    }
}
