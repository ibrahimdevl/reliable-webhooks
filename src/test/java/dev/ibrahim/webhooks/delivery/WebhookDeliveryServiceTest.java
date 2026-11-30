package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.observability.WebhookDeliveryTelemetry;
import dev.ibrahim.webhooks.shared.WebhookTargetValidator;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebhookDeliveryServiceTest {

    private DeliveryStore deliveryStore;
    private WebhookTargetValidator targetValidator;
    private WebhookHttpClient httpClient;
    private SimpleMeterRegistry meterRegistry;
    private WebhookDeliveryService service;

    @BeforeEach
    void setUp() throws Exception {
        deliveryStore = mock(DeliveryStore.class);
        targetValidator = mock(WebhookTargetValidator.class);
        httpClient = mock(WebhookHttpClient.class);
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        when(objectMapper.readTree("{}")).thenReturn(JsonMapper.builder().build().readTree("{}"));
        when(objectMapper.writeValueAsBytes(any()))
                .thenReturn("{\"id\":\"event\"}".getBytes(StandardCharsets.UTF_8));
        when(targetValidator.validateAndNormalize(any()))
                .thenReturn(URI.create("https://example.com/webhook"));

        DeliveryProperties properties = new DeliveryProperties();
        properties.setMaximumAttempts(5);
        properties.setInitialBackoff(Duration.ofSeconds(5));
        properties.setMaximumBackoff(Duration.ofMinutes(5));
        properties.setJitterFactor(0.0);
        meterRegistry = new SimpleMeterRegistry();
        WebhookDeliveryTelemetry telemetry = new WebhookDeliveryTelemetry(
                meterRegistry,
                ObservationRegistry.create()
        );
        service = new WebhookDeliveryService(
                deliveryStore,
                targetValidator,
                objectMapper,
                new WebhookRequestSigner(),
                httpClient,
                new WebhookRetryPolicy(properties),
                properties,
                telemetry
        );
    }

    @Test
    void recordsSuccessfulDelivery() throws Exception {
        ClaimedWebhookEvent claim = claim(1);
        when(httpClient.send(any(), any(), eq(claim), any()))
                .thenReturn(new WebhookHttpResult(204, true, false));
        when(deliveryStore.markDelivered(claim, 204)).thenReturn(true);

        service.deliver(claim);

        verify(deliveryStore).markDelivered(claim, 204);
        assertThat(meterRegistry.get("webhooks.delivery.attempts")
                .tags("outcome", "succeeded", "reason", "none", "http_status_class", "2xx")
                .counter()
                .count()).isEqualTo(1.0);
    }

    @Test
    void recordsRetryableHttpFailure() throws Exception {
        ClaimedWebhookEvent claim = claim(1);
        when(httpClient.send(any(), any(), eq(claim), any()))
                .thenReturn(new WebhookHttpResult(503, false, true));
        when(deliveryStore.scheduleRetry(
                eq(claim),
                eq(503),
                eq("HTTP_503"),
                eq(Duration.ofSeconds(5))
        )).thenReturn(true);

        service.deliver(claim);

        verify(deliveryStore).scheduleRetry(
                claim,
                503,
                "HTTP_503",
                Duration.ofSeconds(5)
        );
        assertThat(meterRegistry.get("webhooks.delivery.attempts")
                .tags(
                        "outcome", "retry_scheduled",
                        "reason", "http_retryable",
                        "http_status_class", "5xx"
                )
                .counter()
                .count()).isEqualTo(1.0);
    }

    private ClaimedWebhookEvent claim(int attemptNumber) {
        return new ClaimedWebhookEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "order.created",
                "{}",
                Instant.parse("2026-11-30T08:00:00Z"),
                attemptNumber,
                UUID.randomUUID(),
                "https://example.com/webhook",
                "c2VjcmV0LWtleQ",
                true
        );
    }
}
