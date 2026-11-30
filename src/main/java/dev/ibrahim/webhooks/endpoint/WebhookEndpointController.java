package dev.ibrahim.webhooks.endpoint;

import dev.ibrahim.webhooks.endpoint.dto.CreateWebhookEndpointRequest;
import dev.ibrahim.webhooks.endpoint.dto.WebhookEndpointResponse;
import dev.ibrahim.webhooks.security.ProjectPrincipal;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/endpoints")
@SecurityRequirement(name = "bearerAuth")
public class WebhookEndpointController {

    private final WebhookEndpointService service;

    public WebhookEndpointController(WebhookEndpointService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookEndpointResponse create(
            @AuthenticationPrincipal ProjectPrincipal principal,
            @Valid @RequestBody CreateWebhookEndpointRequest request
    ) {
        return service.create(principal.projectId(), request);
    }
}
