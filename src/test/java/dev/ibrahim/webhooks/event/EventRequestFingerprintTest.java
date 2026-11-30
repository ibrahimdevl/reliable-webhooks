package dev.ibrahim.webhooks.event;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EventRequestFingerprintTest {

    private final EventRequestFingerprint fingerprint =
            new EventRequestFingerprint(JsonMapper.builder().build());

    @Test
    void ignoresJsonObjectKeyOrder() {
        UUID endpointId = UUID.randomUUID();
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("orderId", "ORD-123");
        first.put("metadata", Map.of("region", "eu", "priority", true));
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("metadata", new LinkedHashMap<>(Map.of("priority", true, "region", "eu")));
        second.put("orderId", "ORD-123");

        byte[] firstHash = fingerprint.calculate(endpointId, "order.created", first);
        byte[] secondHash = fingerprint.calculate(endpointId, "order.created", second);

        assertThat(firstHash).containsExactly(secondHash);
    }

    @Test
    void changesWhenRequestSemanticsChange() {
        UUID endpointId = UUID.randomUUID();
        byte[] original = fingerprint.calculate(
                endpointId,
                "order.created",
                Map.of("orderId", "ORD-123")
        );

        assertThat(fingerprint.calculate(
                endpointId,
                "order.created",
                Map.of("orderId", "ORD-124")
        )).isNotEqualTo(original);
        assertThat(fingerprint.calculate(
                endpointId,
                "order.cancelled",
                Map.of("orderId", "ORD-123")
        )).isNotEqualTo(original);
        assertThat(fingerprint.calculate(
                UUID.randomUUID(),
                "order.created",
                Map.of("orderId", "ORD-123")
        )).isNotEqualTo(original);
    }
}
