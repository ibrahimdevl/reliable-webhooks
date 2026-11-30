package dev.ibrahim.webhooks.endpoint;

import dev.ibrahim.webhooks.endpoint.dto.CreateWebhookEndpointRequest;
import dev.ibrahim.webhooks.endpoint.dto.WebhookEndpointResponse;
import dev.ibrahim.webhooks.shared.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Service
public class WebhookEndpointService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final WebhookEndpointRepository repository;

    public WebhookEndpointService(WebhookEndpointRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public WebhookEndpointResponse create(CreateWebhookEndpointRequest request) {
        String normalizedUrl = validateAndNormalizeUrl(request.targetUrl());
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                request.name().trim(),
                normalizedUrl,
                generateSigningSecret()
        );
        return WebhookEndpointResponse.from(repository.save(endpoint));
    }

    @Transactional(readOnly = true)
    public void requireActive(UUID endpointId) {
        WebhookEndpoint endpoint = repository.findById(endpointId)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook endpoint", endpointId));
        if (!endpoint.isActive()) {
            throw new IllegalArgumentException("Webhook endpoint is inactive");
        }
    }

    private String validateAndNormalizeUrl(String value) {
        try {
            URI uri = new URI(value.trim()).normalize();
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null) {
                throw new IllegalArgumentException("targetUrl must be an absolute HTTP or HTTPS URL");
            }
            if (uri.getUserInfo() != null) {
                throw new IllegalArgumentException("targetUrl must not contain user information");
            }
            return uri.toASCIIString();
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("targetUrl must be a valid URL");
        }
    }

    private String generateSigningSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
