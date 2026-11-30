package dev.ibrahim.webhooks.event;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Component
public class EventRequestFingerprint {

    private final ObjectMapper objectMapper;

    public EventRequestFingerprint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public byte[] calculate(UUID endpointId, String eventType, Map<String, Object> payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            update(digest, endpointId.toString().getBytes(StandardCharsets.UTF_8));
            update(digest, eventType.getBytes(StandardCharsets.UTF_8));
            update(digest, objectMapper.writeValueAsBytes(canonicalize(payload)));
            return digest.digest();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not fingerprint event request", exception);
        }
    }

    private void update(MessageDigest digest, byte[] value) {
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(value.length).array());
        digest.update(value);
    }

    private Object canonicalize(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, child) -> sorted.put(String.valueOf(key), canonicalize(child)));
            return sorted;
        }
        if (value instanceof List<?> list) {
            List<Object> canonical = new ArrayList<>(list.size());
            list.forEach(child -> canonical.add(canonicalize(child)));
            return canonical;
        }
        return value;
    }
}
