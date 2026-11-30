package dev.ibrahim.webhooks.project.dto;

import java.time.Instant;
import java.util.UUID;

public record ProjectProvisioningResponse(
        UUID projectId,
        String projectName,
        String apiKeyName,
        String apiKey,
        Instant createdAt
) {
}
