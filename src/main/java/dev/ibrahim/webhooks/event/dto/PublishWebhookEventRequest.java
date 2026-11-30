package dev.ibrahim.webhooks.event.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record PublishWebhookEventRequest(
        @NotNull UUID endpointId,
        @NotBlank
        @Size(max = 120)
        @Pattern(
                regexp = "[a-zA-Z0-9]+(?:[._-][a-zA-Z0-9]+)*",
                message = "must contain alphanumeric segments separated by dots, underscores, or hyphens"
        )
        String eventType,
        @NotNull Map<String, Object> payload
) {
}
