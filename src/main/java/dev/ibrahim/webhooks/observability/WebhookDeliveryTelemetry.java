package dev.ibrahim.webhooks.observability;

import dev.ibrahim.webhooks.delivery.ClaimedWebhookEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.stereotype.Component;

@Component
public class WebhookDeliveryTelemetry {

    private final MeterRegistry meterRegistry;
    private final ObservationRegistry observationRegistry;

    public WebhookDeliveryTelemetry(
            MeterRegistry meterRegistry,
            ObservationRegistry observationRegistry
    ) {
        this.meterRegistry = meterRegistry;
        this.observationRegistry = observationRegistry;
    }

    public Poll startPoll() {
        return new Poll();
    }

    public Attempt startAttempt(ClaimedWebhookEvent claim) {
        return new Attempt(claim);
    }

    public void recordClaimed(int count) {
        if (count > 0) {
            Counter.builder("webhooks.delivery.claimed")
                    .description("Webhook events claimed for delivery")
                    .register(meterRegistry)
                    .increment(count);
        }
    }

    public void recordStaleCompletion(String operation) {
        Counter.builder("webhooks.delivery.stale.completions")
                .description("Delivery completions rejected because their claim was stale")
                .tag("operation", operation)
                .register(meterRegistry)
                .increment();
    }

    public final class Poll implements AutoCloseable {

        private final Timer.Sample timer = Timer.start(meterRegistry);
        private final Observation observation = Observation.start("webhook.worker.poll", observationRegistry);
        private String outcome = "success";
        private boolean closed;

        public void error(RuntimeException exception) {
            outcome = "error";
            observation.error(exception);
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            observation.lowCardinalityKeyValue("outcome", outcome);
            timer.stop(Timer.builder("webhooks.worker.poll")
                    .description("Webhook worker polling duration")
                    .tag("outcome", outcome)
                    .publishPercentileHistogram()
                    .register(meterRegistry));
            observation.stop();
        }
    }

    public final class Attempt implements AutoCloseable {

        private final Timer.Sample timer = Timer.start(meterRegistry);
        private final Observation observation;
        private String outcome = "incomplete";
        private String reason = "internal_error";
        private String statusClass = "none";
        private boolean completed;
        private boolean closed;

        private Attempt(ClaimedWebhookEvent claim) {
            this.observation = Observation.createNotStarted("webhook.delivery.attempt", observationRegistry)
                    .highCardinalityKeyValue("webhook.event.id", claim.eventId().toString())
                    .highCardinalityKeyValue("webhook.endpoint.id", claim.endpointId().toString())
                    .highCardinalityKeyValue("webhook.event.type", claim.eventType())
                    .highCardinalityKeyValue("webhook.attempt.number", Integer.toString(claim.attemptNumber()))
                    .start();
        }

        public Observation.Scope openScope() {
            return observation.openScope();
        }

        public void complete(String outcome, String reason, Integer httpStatus) {
            this.outcome = outcome;
            this.reason = reason;
            this.statusClass = httpStatusClass(httpStatus);
            this.completed = true;
        }

        public void error(RuntimeException exception) {
            observation.error(exception);
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (!completed) {
                outcome = "incomplete";
                reason = "internal_error";
                statusClass = "none";
            }
            Counter.builder("webhooks.delivery.attempts")
                    .description("Webhook delivery attempt outcomes")
                    .tag("outcome", outcome)
                    .tag("reason", reason)
                    .tag("http_status_class", statusClass)
                    .register(meterRegistry)
                    .increment();
            timer.stop(Timer.builder("webhooks.delivery.attempt.duration")
                    .description("Webhook delivery attempt duration")
                    .tag("outcome", outcome)
                    .publishPercentileHistogram()
                    .register(meterRegistry));
            observation.lowCardinalityKeyValue("outcome", outcome);
            observation.lowCardinalityKeyValue("reason", reason);
            observation.lowCardinalityKeyValue("http.status_class", statusClass);
            observation.stop();
        }
    }

    private String httpStatusClass(Integer status) {
        if (status == null) {
            return "none";
        }
        return switch (status / 100) {
            case 2 -> "2xx";
            case 3 -> "3xx";
            case 4 -> "4xx";
            case 5 -> "5xx";
            default -> "other";
        };
    }
}
