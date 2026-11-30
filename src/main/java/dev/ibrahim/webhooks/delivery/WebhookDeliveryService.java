package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.observability.WebhookDeliveryTelemetry;
import dev.ibrahim.webhooks.shared.WebhookTargetValidator;
import io.micrometer.observation.Observation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;

@Service
public class WebhookDeliveryService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebhookDeliveryService.class);

    private final DeliveryStore deliveryStore;
    private final WebhookTargetValidator targetValidator;
    private final ObjectMapper objectMapper;
    private final WebhookRequestSigner requestSigner;
    private final WebhookHttpClient httpClient;
    private final WebhookRetryPolicy retryPolicy;
    private final DeliveryProperties properties;
    private final WebhookDeliveryTelemetry telemetry;

    public WebhookDeliveryService(
            DeliveryStore deliveryStore,
            WebhookTargetValidator targetValidator,
            ObjectMapper objectMapper,
            WebhookRequestSigner requestSigner,
            WebhookHttpClient httpClient,
            WebhookRetryPolicy retryPolicy,
            DeliveryProperties properties,
            WebhookDeliveryTelemetry telemetry
    ) {
        this.deliveryStore = deliveryStore;
        this.targetValidator = targetValidator;
        this.objectMapper = objectMapper;
        this.requestSigner = requestSigner;
        this.httpClient = httpClient;
        this.retryPolicy = retryPolicy;
        this.properties = properties;
        this.telemetry = telemetry;
    }

    public void deliver(ClaimedWebhookEvent claim) {
        WebhookDeliveryTelemetry.Attempt attempt = telemetry.startAttempt(claim);
        try (Observation.Scope ignored = attempt.openScope()) {
            deliverObserved(claim, attempt);
        } catch (RuntimeException exception) {
            attempt.error(exception);
            throw exception;
        } finally {
            attempt.close();
        }
    }

    private void deliverObserved(
            ClaimedWebhookEvent claim,
            WebhookDeliveryTelemetry.Attempt attempt
    ) {
        if (!claim.endpointActive()) {
            markFailed(claim, null, "INACTIVE_ENDPOINT", "inactive_endpoint", attempt);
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
            LOGGER.atWarn()
                    .addKeyValue("event_id", claim.eventId())
                    .addKeyValue("attempt_number", claim.attemptNumber())
                    .addKeyValue("exception_type", exception.getClass().getName())
                    .log("Webhook request preparation failed");
            markFailed(claim, null, "REQUEST_PREPARATION_FAILED", "invalid_request", attempt);
            return;
        }

        try {
            WebhookHttpResult result = httpClient.send(target, body, claim, signature);
            if (result.successful()) {
                if (deliveryStore.markDelivered(claim, result.statusCode())) {
                    attempt.complete("succeeded", "none", result.statusCode());
                    LOGGER.atDebug()
                            .addKeyValue("event_id", claim.eventId())
                            .addKeyValue("attempt_number", claim.attemptNumber())
                            .addKeyValue("http_status", result.statusCode())
                            .addKeyValue("delivery_outcome", "succeeded")
                            .log("Webhook delivery succeeded");
                } else {
                    staleClaim(claim, "delivered", attempt);
                }
                return;
            }

            String errorCode = "HTTP_" + result.statusCode();
            if (result.retryable()) {
                retryOrFail(claim, result.statusCode(), errorCode, "http_retryable", attempt);
            } else {
                markFailed(claim, result.statusCode(), errorCode, "http_permanent", attempt);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            attempt.complete("incomplete", "interrupted", null);
            LOGGER.atInfo()
                    .addKeyValue("event_id", claim.eventId())
                    .addKeyValue("attempt_number", claim.attemptNumber())
                    .addKeyValue("delivery_outcome", "incomplete")
                    .addKeyValue("failure_reason", "interrupted")
                    .log("Webhook delivery interrupted; lease recovery will retry it");
        } catch (IOException exception) {
            retryOrFail(claim, null, "HTTP_TRANSPORT_ERROR", "io_error", attempt);
        }
    }

    private void retryOrFail(
            ClaimedWebhookEvent claim,
            Integer httpStatus,
            String errorCode,
            String reason,
            WebhookDeliveryTelemetry.Attempt attempt
    ) {
        if (claim.attemptNumber() >= properties.getMaximumAttempts()) {
            markFailed(claim, httpStatus, "MAXIMUM_ATTEMPTS_REACHED", "max_attempts", attempt);
            return;
        }

        Duration delay = retryPolicy.nextDelay(claim.attemptNumber());
        boolean updated = deliveryStore.scheduleRetry(claim, httpStatus, errorCode, delay);
        if (updated) {
            attempt.complete("retry_scheduled", reason, httpStatus);
            LOGGER.atInfo()
                    .addKeyValue("event_id", claim.eventId())
                    .addKeyValue("attempt_number", claim.attemptNumber())
                    .addKeyValue("http_status", httpStatus)
                    .addKeyValue("delivery_outcome", "retry_scheduled")
                    .addKeyValue("failure_reason", reason)
                    .addKeyValue("retry_delay_ms", delay.toMillis())
                    .log("Webhook delivery retry scheduled");
        } else {
            staleClaim(claim, "retry", attempt);
        }
    }

    private void markFailed(
            ClaimedWebhookEvent claim,
            Integer httpStatus,
            String errorCode,
            String reason,
            WebhookDeliveryTelemetry.Attempt attempt
    ) {
        if (deliveryStore.markFailed(claim, httpStatus, errorCode)) {
            attempt.complete("failed", reason, httpStatus);
            LOGGER.atWarn()
                    .addKeyValue("event_id", claim.eventId())
                    .addKeyValue("attempt_number", claim.attemptNumber())
                    .addKeyValue("http_status", httpStatus)
                    .addKeyValue("delivery_outcome", "failed")
                    .addKeyValue("failure_reason", reason)
                    .log("Webhook delivery permanently failed");
        } else {
            staleClaim(claim, "failed", attempt);
        }
    }

    private void staleClaim(
            ClaimedWebhookEvent claim,
            String operation,
            WebhookDeliveryTelemetry.Attempt attempt
    ) {
        telemetry.recordStaleCompletion(operation);
        attempt.complete("incomplete", "stale_claim", null);
        LOGGER.atWarn()
                .addKeyValue("event_id", claim.eventId())
                .addKeyValue("attempt_number", claim.attemptNumber())
                .addKeyValue("operation", operation)
                .log("Ignored stale delivery completion");
    }
}
