package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.delivery.dto.DeliveryAttemptResponse;
import dev.ibrahim.webhooks.security.ProjectPrincipal;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events/{eventId}/deliveries")
@SecurityRequirement(name = "bearerAuth")
public class DeliveryAttemptController {

    private final DeliveryAttemptService service;

    public DeliveryAttemptController(DeliveryAttemptService service) {
        this.service = service;
    }

    @GetMapping
    public List<DeliveryAttemptResponse> getForEvent(
            @AuthenticationPrincipal ProjectPrincipal principal,
            @PathVariable UUID eventId
    ) {
        return service.getForEvent(principal.projectId(), eventId);
    }
}
