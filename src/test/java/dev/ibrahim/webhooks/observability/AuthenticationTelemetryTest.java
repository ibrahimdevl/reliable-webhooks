package dev.ibrahim.webhooks.observability;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuthenticationTelemetryTest {

    @Test
    void recordsOnlyBoundedCredentialAndOutcomeTags() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AuthenticationTelemetry telemetry = new AuthenticationTelemetry(registry);

        telemetry.record("api_key", "success");
        telemetry.record("malformed", "failure");

        assertThat(registry.get("webhooks.authentication.attempts")
                .tags("credential_type", "api_key", "outcome", "success")
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(registry.get("webhooks.authentication.attempts")
                .tags("credential_type", "malformed", "outcome", "failure")
                .counter()
                .count()).isEqualTo(1.0);
    }
}
