package dev.ibrahim.webhooks.event;

import dev.ibrahim.webhooks.event.dto.PublishWebhookEventRequest;
import dev.ibrahim.webhooks.event.dto.WebhookEventResponse;
import dev.ibrahim.webhooks.security.ProjectPrincipal;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events")
@SecurityRequirement(name = "bearerAuth")
public class WebhookEventController {

    private final WebhookEventService service;

    public WebhookEventController(WebhookEventService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<WebhookEventResponse> publish(
            @AuthenticationPrincipal ProjectPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody PublishWebhookEventRequest request
    ) {
        EventPublishResult result = service.publish(principal.projectId(), idempotencyKey, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{eventId}")
                .buildAndExpand(result.event().id())
                .toUri();
        return ResponseEntity.accepted()
                .location(location)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(result.event());
    }

    @GetMapping("/{eventId}")
    public WebhookEventResponse get(
            @AuthenticationPrincipal ProjectPrincipal principal,
            @PathVariable UUID eventId
    ) {
        return service.get(principal.projectId(), eventId);
    }
}
