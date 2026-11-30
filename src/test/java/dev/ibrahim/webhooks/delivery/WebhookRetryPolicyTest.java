package dev.ibrahim.webhooks.delivery;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookRetryPolicyTest {

    private WebhookRetryPolicy retryPolicy;

    @BeforeEach
    void setUp() {
        DeliveryProperties properties = new DeliveryProperties();
        properties.setInitialBackoff(Duration.ofSeconds(5));
        properties.setMaximumBackoff(Duration.ofMinutes(1));
        properties.setJitterFactor(0.0);
        retryPolicy = new WebhookRetryPolicy(properties);
    }

    @Test
    void doublesDelayForEachAttempt() {
        assertThat(retryPolicy.nextDelay(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(retryPolicy.nextDelay(2)).isEqualTo(Duration.ofSeconds(10));
        assertThat(retryPolicy.nextDelay(3)).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    void capsDelayAtConfiguredMaximum() {
        assertThat(retryPolicy.nextDelay(5)).isEqualTo(Duration.ofMinutes(1));
        assertThat(retryPolicy.nextDelay(Integer.MAX_VALUE)).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void treatsNonPositiveAttemptsAsFirstAttempt() {
        assertThat(retryPolicy.nextDelay(0)).isEqualTo(Duration.ofSeconds(5));
        assertThat(retryPolicy.nextDelay(-10)).isEqualTo(Duration.ofSeconds(5));
    }
}
