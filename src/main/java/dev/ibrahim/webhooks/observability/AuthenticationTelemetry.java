package dev.ibrahim.webhooks.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class AuthenticationTelemetry {

    private final MeterRegistry meterRegistry;

    public AuthenticationTelemetry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void record(String credentialType, String outcome) {
        Counter.builder("webhooks.authentication.attempts")
                .description("Bearer authentication attempts")
                .tag("credential_type", credentialType)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .increment();
    }
}
