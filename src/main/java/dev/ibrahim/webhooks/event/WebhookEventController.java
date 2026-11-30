package dev.ibrahim.webhooks.event;

import dev.ibrahim.webhooks.event.dto.PublishWebhookEventRequest;
import dev.ibrahim.webhooks.event.dto.WebhookEventResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events")
public class WebhookEventController {

    private final WebhookEventService service;

    public WebhookEventController(WebhookEventService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<WebhookEventResponse> publish(@Valid @RequestBody PublishWebhookEventRequest request) {
        WebhookEventResponse event = service.publish(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{eventId}")
                .buildAndExpand(event.id())
                .toUri();
        return ResponseEntity.accepted().location(location).body(event);
    }

    @GetMapping("/{eventId}")
    public WebhookEventResponse get(@PathVariable UUID eventId) {
        return service.get(eventId);
    }
}
