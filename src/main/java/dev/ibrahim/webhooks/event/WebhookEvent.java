package dev.ibrahim.webhooks.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "webhook_events")
public class WebhookEvent {

    @Id
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "endpoint_id", nullable = false)
    private UUID endpointId;

    @Column(name = "event_type", nullable = false, length = 120)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WebhookEventStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "idempotency_key", length = 255)
    private String idempotencyKey;

    @Column(name = "request_fingerprint")
    private byte[] requestFingerprint;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected WebhookEvent() {
    }

    private WebhookEvent(
            UUID id,
            UUID projectId,
            UUID endpointId,
            String eventType,
            Map<String, Object> payload,
            String idempotencyKey,
            byte[] requestFingerprint,
            Instant createdAt
    ) {
        this.id = id;
        this.projectId = projectId;
        this.endpointId = endpointId;
        this.eventType = eventType;
        this.payload = new LinkedHashMap<>(payload);
        this.status = WebhookEventStatus.PENDING;
        this.attemptCount = 0;
        this.nextAttemptAt = createdAt;
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = Arrays.copyOf(requestFingerprint, requestFingerprint.length);
        this.createdAt = createdAt;
    }

    public static WebhookEvent create(
            UUID projectId,
            UUID endpointId,
            String eventType,
            Map<String, Object> payload,
            String idempotencyKey,
            byte[] requestFingerprint
    ) {
        Instant now = Instant.now();
        return new WebhookEvent(
                UUID.randomUUID(),
                projectId,
                endpointId,
                eventType,
                payload,
                idempotencyKey,
                requestFingerprint,
                now
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public UUID getEndpointId() {
        return endpointId;
    }

    public String getEventType() {
        return eventType;
    }

    public Map<String, Object> getPayload() {
        return new LinkedHashMap<>(payload);
    }

    public WebhookEventStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
