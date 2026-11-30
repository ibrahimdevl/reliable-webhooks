package dev.ibrahim.webhooks.endpoint;

import dev.ibrahim.webhooks.endpoint.dto.CreateWebhookEndpointRequest;
import dev.ibrahim.webhooks.endpoint.dto.WebhookEndpointResponse;
import dev.ibrahim.webhooks.shared.ResourceNotFoundException;
import dev.ibrahim.webhooks.shared.WebhookTargetValidator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Service
public class WebhookEndpointService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final WebhookEndpointRepository repository;
    private final WebhookTargetValidator targetValidator;

    public WebhookEndpointService(
            WebhookEndpointRepository repository,
            WebhookTargetValidator targetValidator
    ) {
        this.repository = repository;
        this.targetValidator = targetValidator;
    }

    @Transactional
    public WebhookEndpointResponse create(UUID projectId, CreateWebhookEndpointRequest request) {
        URI targetUri = targetValidator.validateAndNormalize(request.targetUrl());
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                projectId,
                request.name().trim(),
                targetUri.toASCIIString(),
                generateSigningSecret()
        );
        return WebhookEndpointResponse.from(repository.save(endpoint));
    }

    @Transactional(readOnly = true)
    public void requireActive(UUID projectId, UUID endpointId) {
        WebhookEndpoint endpoint = repository.findByIdAndProjectId(endpointId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook endpoint", endpointId));
        if (!endpoint.isActive()) {
            throw new IllegalArgumentException("Webhook endpoint is inactive");
        }
    }

    private String generateSigningSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
