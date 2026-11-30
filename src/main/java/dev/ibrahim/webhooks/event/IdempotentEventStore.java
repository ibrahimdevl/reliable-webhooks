package dev.ibrahim.webhooks.event;

import dev.ibrahim.webhooks.event.dto.PublishWebhookEventRequest;
import dev.ibrahim.webhooks.event.dto.WebhookEventResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

@Repository
public class IdempotentEventStore {

    private final JdbcClient jdbcClient;
    private final ObjectMapper objectMapper;
    private final WebhookEventRepository eventRepository;

    public IdempotentEventStore(
            JdbcClient jdbcClient,
            ObjectMapper objectMapper,
            WebhookEventRepository eventRepository
    ) {
        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
        this.eventRepository = eventRepository;
    }

    @Transactional
    public EventPublishResult publish(
            UUID projectId,
            String idempotencyKey,
            byte[] fingerprint,
            PublishWebhookEventRequest request
    ) {
        UUID eventId = UUID.randomUUID();
        int inserted = jdbcClient.sql("""
                        INSERT INTO webhook_events (
                            id,
                            project_id,
                            endpoint_id,
                            event_type,
                            payload,
                            status,
                            attempt_count,
                            next_attempt_at,
                            idempotency_key,
                            request_fingerprint,
                            created_at
                        ) VALUES (
                            :id,
                            :projectId,
                            :endpointId,
                            :eventType,
                            CAST(:payload AS jsonb),
                            'PENDING',
                            0,
                            CURRENT_TIMESTAMP,
                            :idempotencyKey,
                            :fingerprint,
                            CURRENT_TIMESTAMP
                        )
                        ON CONFLICT (project_id, idempotency_key) DO NOTHING
                        """)
                .param("id", eventId)
                .param("projectId", projectId)
                .param("endpointId", request.endpointId())
                .param("eventType", request.eventType())
                .param("payload", writePayload(request))
                .param("idempotencyKey", idempotencyKey)
                .param("fingerprint", fingerprint)
                .update();

        boolean replayed = inserted == 0;
        if (replayed) {
            ExistingEvent existing = loadExisting(projectId, idempotencyKey);
            if (!MessageDigest.isEqual(fingerprint, existing.fingerprint())) {
                throw new IdempotencyConflictException();
            }
            eventId = existing.eventId();
        }

        WebhookEvent event = eventRepository.findByIdAndProjectId(eventId, projectId)
                .orElseThrow(() -> new IllegalStateException("Published event could not be loaded"));
        return new EventPublishResult(WebhookEventResponse.from(event), replayed);
    }

    private ExistingEvent loadExisting(UUID projectId, String idempotencyKey) {
        List<ExistingEvent> existing = jdbcClient.sql("""
                        SELECT id, request_fingerprint
                        FROM webhook_events
                        WHERE project_id = :projectId
                          AND idempotency_key = :idempotencyKey
                        """)
                .param("projectId", projectId)
                .param("idempotencyKey", idempotencyKey)
                .query((resultSet, rowNumber) -> new ExistingEvent(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getBytes("request_fingerprint")
                ))
                .list();
        if (existing.size() != 1) {
            throw new IllegalStateException("Idempotent event could not be resolved");
        }
        return existing.getFirst();
    }

    private String writePayload(PublishWebhookEventRequest request) {
        try {
            return objectMapper.writeValueAsString(request.payload());
        } catch (Exception exception) {
            throw new IllegalArgumentException("Event payload could not be serialized", exception);
        }
    }

    private record ExistingEvent(UUID eventId, byte[] fingerprint) {
    }
}
