package dev.ibrahim.webhooks.delivery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_delivery_attempts")
public class DeliveryAttempt {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "claim_token", nullable = false)
    private UUID claimToken;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DeliveryAttemptStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    protected DeliveryAttempt() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public DeliveryAttemptStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }
}
