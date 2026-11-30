package dev.ibrahim.webhooks.observability;

import dev.ibrahim.webhooks.delivery.ClaimedWebhookEvent;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookDeliveryTelemetryTest {

    private SimpleMeterRegistry meterRegistry;
    private WebhookDeliveryTelemetry telemetry;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        telemetry = new WebhookDeliveryTelemetry(meterRegistry, ObservationRegistry.create());
    }

    @Test
    void recordsBoundedAttemptOutcomeTags() {
        try (WebhookDeliveryTelemetry.Attempt attempt = telemetry.startAttempt(claim())) {
            attempt.complete("retry_scheduled", "http_retryable", 503);
        }

        assertThat(meterRegistry.get("webhooks.delivery.attempts")
                .tags(
                        "outcome", "retry_scheduled",
                        "reason", "http_retryable",
                        "http_status_class", "5xx"
                )
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("webhooks.delivery.attempt.duration")
                .tag("outcome", "retry_scheduled")
                .timer()
                .count()).isEqualTo(1L);

        Set<String> tagKeys = meterRegistry.getMeters().stream()
                .map(Meter::getId)
                .flatMap(id -> id.getTags().stream())
                .map(tag -> tag.getKey())
                .collect(Collectors.toSet());
        assertThat(tagKeys).doesNotContain(
                "event_id",
                "endpoint_id",
                "project_id",
                "event_type",
                "target_url",
                "host"
        );
    }

    @Test
    void recordsPollErrorsClaimsAndStaleCompletions() {
        try (WebhookDeliveryTelemetry.Poll poll = telemetry.startPoll()) {
            poll.error(new IllegalStateException("database unavailable"));
        }
        telemetry.recordClaimed(3);
        telemetry.recordStaleCompletion("retry");

        assertThat(meterRegistry.get("webhooks.worker.poll")
                .tag("outcome", "error")
                .timer()
                .count()).isEqualTo(1L);
        assertThat(meterRegistry.get("webhooks.delivery.claimed")
                .counter()
                .count()).isEqualTo(3.0);
        assertThat(meterRegistry.get("webhooks.delivery.stale.completions")
                .tag("operation", "retry")
                .counter()
                .count()).isEqualTo(1.0);
    }

    private ClaimedWebhookEvent claim() {
        return new ClaimedWebhookEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "order.created",
                "{}",
                Instant.parse("2026-11-30T08:00:00Z"),
                1,
                UUID.randomUUID(),
                "https://example.com/webhook",
                "c2VjcmV0LWtleQ",
                true
        );
    }
}
