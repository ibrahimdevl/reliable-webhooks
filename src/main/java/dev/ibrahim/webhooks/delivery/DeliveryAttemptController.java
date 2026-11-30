package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.delivery.dto.DeliveryAttemptResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events/{eventId}/deliveries")
public class DeliveryAttemptController {

    private final DeliveryAttemptService service;

    public DeliveryAttemptController(DeliveryAttemptService service) {
        this.service = service;
    }

    @GetMapping
    public List<DeliveryAttemptResponse> getForEvent(@PathVariable UUID eventId) {
        return service.getForEvent(eventId);
    }
}
