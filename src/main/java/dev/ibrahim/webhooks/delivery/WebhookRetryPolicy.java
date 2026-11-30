package dev.ibrahim.webhooks.delivery;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class WebhookRetryPolicy {

    private final DeliveryProperties properties;

    public WebhookRetryPolicy(DeliveryProperties properties) {
        this.properties = properties;
    }

    public Duration nextDelay(int attemptNumber) {
        long initialMillis = properties.getInitialBackoff().toMillis();
        long maximumMillis = properties.getMaximumBackoff().toMillis();
        int exponent = Math.max(0, Math.min(attemptNumber - 1, 62));

        long exponentialMillis;
        try {
            exponentialMillis = Math.multiplyExact(initialMillis, 1L << exponent);
        } catch (ArithmeticException exception) {
            exponentialMillis = maximumMillis;
        }

        long cappedMillis = Math.min(exponentialMillis, maximumMillis);
        double jitter = properties.getJitterFactor();
        double factor = jitter == 0.0
                ? 1.0
                : ThreadLocalRandom.current().nextDouble(1.0 - jitter, 1.0 + jitter);
        long jitteredMillis = Math.round(cappedMillis * factor);
        return Duration.ofMillis(Math.max(1, Math.min(jitteredMillis, maximumMillis)));
    }
}
