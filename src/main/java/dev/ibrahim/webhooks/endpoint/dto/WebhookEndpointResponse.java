package dev.ibrahim.webhooks.endpoint.dto;

import dev.ibrahim.webhooks.endpoint.WebhookEndpoint;

import java.time.Instant;
import java.util.UUID;

public record WebhookEndpointResponse(
        UUID id,
        String name,
        String targetUrl,
        String signingSecret,
        boolean active,
        Instant createdAt
) {
    public static WebhookEndpointResponse from(WebhookEndpoint endpoint) {
        return new WebhookEndpointResponse(
                endpoint.getId(),
                endpoint.getName(),
                endpoint.getTargetUrl(),
                endpoint.getSigningSecret(),
                endpoint.isActive(),
                endpoint.getCreatedAt()
        );
    }
}
