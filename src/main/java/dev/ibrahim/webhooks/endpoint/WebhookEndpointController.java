package dev.ibrahim.webhooks.endpoint;

import dev.ibrahim.webhooks.endpoint.dto.CreateWebhookEndpointRequest;
import dev.ibrahim.webhooks.endpoint.dto.WebhookEndpointResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/endpoints")
public class WebhookEndpointController {

    private final WebhookEndpointService service;

    public WebhookEndpointController(WebhookEndpointService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookEndpointResponse create(@Valid @RequestBody CreateWebhookEndpointRequest request) {
        return service.create(request);
    }
}
