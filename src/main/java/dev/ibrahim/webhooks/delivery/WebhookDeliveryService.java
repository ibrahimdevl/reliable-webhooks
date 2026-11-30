package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.shared.WebhookTargetValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;

@Service
public class WebhookDeliveryService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebhookDeliveryService.class);
    private static final int MAXIMUM_ERROR_LENGTH = 1000;

    private final DeliveryStore deliveryStore;
    private final WebhookTargetValidator targetValidator;
    private final ObjectMapper objectMapper;
    private final WebhookRequestSigner requestSigner;
    private final WebhookHttpClient httpClient;
    private final WebhookRetryPolicy retryPolicy;
    private final DeliveryProperties properties;

    public WebhookDeliveryService(
            DeliveryStore deliveryStore,
            WebhookTargetValidator targetValidator,
            ObjectMapper objectMapper,
            WebhookRequestSigner requestSigner,
            WebhookHttpClient httpClient,
            WebhookRetryPolicy retryPolicy,
            DeliveryProperties properties
    ) {
        this.deliveryStore = deliveryStore;
        this.targetValidator = targetValidator;
        this.objectMapper = objectMapper;
        this.requestSigner = requestSigner;
        this.httpClient = httpClient;
        this.retryPolicy = retryPolicy;
        this.properties = properties;
    }

    public void deliver(ClaimedWebhookEvent claim) {
        if (!claim.endpointActive()) {
            markFailed(claim, null, "Webhook endpoint is inactive");
            return;
        }

        URI target;
        byte[] body;
        WebhookSignature signature;
        try {
            target = targetValidator.validateAndNormalize(claim.targetUrl());
            JsonNode payload = objectMapper.readTree(claim.payloadJson());
            body = objectMapper.writeValueAsBytes(new WebhookDeliveryPayload(
                    claim.eventId(),
                    claim.eventType(),
                    claim.eventCreatedAt(),
                    payload
            ));
            signature = requestSigner.sign(body, claim.signingSecret(), Instant.now());
        } catch (IllegalArgumentException | IllegalStateException | JacksonException exception) {
            markFailed(claim, null, safeMessage(exception));
            return;
        }

        try {
            WebhookHttpResult result = httpClient.send(target, body, claim, signature);
            if (result.successful()) {
                if (!deliveryStore.markDelivered(claim, result.statusCode())) {
                    logStaleClaim(claim);
                }
                return;
            }

            String error = "Webhook endpoint returned HTTP " + result.statusCode();
            if (result.retryable()) {
                retryOrFail(claim, result.statusCode(), error);
            } else {
                markFailed(claim, result.statusCode(), error);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOGGER.info("Webhook delivery interrupted for event {}; its lease will expire", claim.eventId());
        } catch (IOException exception) {
            retryOrFail(claim, null, safeMessage(exception));
        }
    }

    private void retryOrFail(ClaimedWebhookEvent claim, Integer httpStatus, String error) {
        if (claim.attemptNumber() >= properties.getMaximumAttempts()) {
            markFailed(claim, httpStatus, error + "; maximum attempts reached");
            return;
        }

        boolean updated = deliveryStore.scheduleRetry(
                claim,
                httpStatus,
                truncate(error),
                retryPolicy.nextDelay(claim.attemptNumber())
        );
        if (!updated) {
            logStaleClaim(claim);
        }
    }

    private void markFailed(ClaimedWebhookEvent claim, Integer httpStatus, String error) {
        if (!deliveryStore.markFailed(claim, httpStatus, truncate(error))) {
            logStaleClaim(claim);
        }
    }

    private void logStaleClaim(ClaimedWebhookEvent claim) {
        LOGGER.warn(
                "Ignored stale delivery completion for event {} and attempt {}",
                claim.eventId(),
                claim.attemptNumber()
        );
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return exception.getClass().getSimpleName();
        }
        return exception.getClass().getSimpleName() + ": " + message;
    }

    private String truncate(String value) {
        if (value.length() <= MAXIMUM_ERROR_LENGTH) {
            return value;
        }
        return value.substring(0, MAXIMUM_ERROR_LENGTH);
    }
}
