package dev.ibrahim.webhooks.endpoint.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateWebhookEndpointRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 2048) String targetUrl
) {
}
