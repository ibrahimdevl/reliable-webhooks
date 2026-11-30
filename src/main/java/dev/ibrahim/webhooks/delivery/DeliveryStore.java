package dev.ibrahim.webhooks.delivery;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class DeliveryStore {

    private final JdbcClient jdbcClient;

    public DeliveryStore(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional
    public List<ClaimedWebhookEvent> claimDue(
            int batchSize,
            Duration leaseDuration,
            int maximumAttempts
    ) {
        recoverExpiredLeases(maximumAttempts);

        UUID claimToken = UUID.randomUUID();
        List<ClaimedWebhookEvent> claims = jdbcClient.sql("""
                        WITH candidates AS (
                            SELECT event.id
                            FROM webhook_events event
                            WHERE event.status IN ('PENDING', 'RETRY_SCHEDULED')
                              AND event.next_attempt_at <= CURRENT_TIMESTAMP
                              AND event.attempt_count < :maximumAttempts
                            ORDER BY event.next_attempt_at, event.created_at
                            FOR UPDATE SKIP LOCKED
                            LIMIT :batchSize
                        ), claimed AS (
                            UPDATE webhook_events event
                            SET status = 'PROCESSING',
                                attempt_count = event.attempt_count + 1,
                                claim_token = :claimToken,
                                locked_until = CURRENT_TIMESTAMP
                                    + (:leaseMilliseconds * INTERVAL '1 millisecond')
                            FROM candidates
                            WHERE event.id = candidates.id
                            RETURNING event.id,
                                      event.endpoint_id,
                                      event.event_type,
                                      event.payload,
                                      event.created_at,
                                      event.attempt_count,
                                      event.claim_token
                        )
                        SELECT claimed.id AS event_id,
                               claimed.endpoint_id,
                               claimed.event_type,
                               claimed.payload::text AS payload_json,
                               claimed.created_at,
                               claimed.attempt_count,
                               claimed.claim_token,
                               endpoint.target_url,
                               endpoint.signing_secret,
                               endpoint.active
                        FROM claimed
                        JOIN webhook_endpoints endpoint ON endpoint.id = claimed.endpoint_id
                        ORDER BY claimed.created_at
                        """)
                .param("maximumAttempts", maximumAttempts)
                .param("batchSize", batchSize)
                .param("claimToken", claimToken)
                .param("leaseMilliseconds", leaseDuration.toMillis())
                .query((resultSet, rowNumber) -> new ClaimedWebhookEvent(
                        resultSet.getObject("event_id", UUID.class),
                        resultSet.getObject("endpoint_id", UUID.class),
                        resultSet.getString("event_type"),
                        resultSet.getString("payload_json"),
                        resultSet.getTimestamp("created_at").toInstant(),
                        resultSet.getInt("attempt_count"),
                        resultSet.getObject("claim_token", UUID.class),
                        resultSet.getString("target_url"),
                        resultSet.getString("signing_secret"),
                        resultSet.getBoolean("active")
                ))
                .list();

        for (ClaimedWebhookEvent claim : claims) {
            jdbcClient.sql("""
                            INSERT INTO webhook_delivery_attempts (
                                id,
                                event_id,
                                attempt_number,
                                claim_token,
                                status,
                                started_at
                            ) VALUES (
                                :id,
                                :eventId,
                                :attemptNumber,
                                :claimToken,
                                'IN_PROGRESS',
                                CURRENT_TIMESTAMP
                            )
                            """)
                    .param("id", UUID.randomUUID())
                    .param("eventId", claim.eventId())
                    .param("attemptNumber", claim.attemptNumber())
                    .param("claimToken", claim.claimToken())
                    .update();
        }

        return claims;
    }

    @Transactional
    public boolean markDelivered(ClaimedWebhookEvent claim, int httpStatus) {
        int eventRows = jdbcClient.sql("""
                        UPDATE webhook_events
                        SET status = 'DELIVERED',
                            delivered_at = CURRENT_TIMESTAMP,
                            locked_until = NULL,
                            claim_token = NULL,
                            last_error = NULL
                        WHERE id = :eventId
                          AND status = 'PROCESSING'
                          AND claim_token = :claimToken
                        """)
                .param("eventId", claim.eventId())
                .param("claimToken", claim.claimToken())
                .update();

        if (eventRows == 0) {
            return false;
        }

        completeAttempt(claim, "SUCCEEDED", httpStatus, null, null);
        return true;
    }

    @Transactional
    public boolean scheduleRetry(
            ClaimedWebhookEvent claim,
            Integer httpStatus,
            String errorMessage,
            Duration delay
    ) {
        List<Instant> nextAttempts = jdbcClient.sql("""
                        UPDATE webhook_events
                        SET status = 'RETRY_SCHEDULED',
                            next_attempt_at = CURRENT_TIMESTAMP
                                + (:delayMilliseconds * INTERVAL '1 millisecond'),
                            locked_until = NULL,
                            claim_token = NULL,
                            last_error = :errorMessage
                        WHERE id = :eventId
                          AND status = 'PROCESSING'
                          AND claim_token = :claimToken
                        RETURNING next_attempt_at
                        """)
                .param("delayMilliseconds", delay.toMillis())
                .param("errorMessage", errorMessage)
                .param("eventId", claim.eventId())
                .param("claimToken", claim.claimToken())
                .query((resultSet, rowNumber) -> resultSet.getTimestamp("next_attempt_at").toInstant())
                .list();

        if (nextAttempts.isEmpty()) {
            return false;
        }

        completeAttempt(claim, "RETRY_SCHEDULED", httpStatus, errorMessage, nextAttempts.getFirst());
        return true;
    }

    @Transactional
    public boolean markFailed(
            ClaimedWebhookEvent claim,
            Integer httpStatus,
            String errorMessage
    ) {
        int eventRows = jdbcClient.sql("""
                        UPDATE webhook_events
                        SET status = 'FAILED',
                            locked_until = NULL,
                            claim_token = NULL,
                            last_error = :errorMessage
                        WHERE id = :eventId
                          AND status = 'PROCESSING'
                          AND claim_token = :claimToken
                        """)
                .param("errorMessage", errorMessage)
                .param("eventId", claim.eventId())
                .param("claimToken", claim.claimToken())
                .update();

        if (eventRows == 0) {
            return false;
        }

        completeAttempt(claim, "FAILED", httpStatus, errorMessage, null);
        return true;
    }

    private void recoverExpiredLeases(int maximumAttempts) {
        jdbcClient.sql("""
                        UPDATE webhook_delivery_attempts attempt
                        SET status = 'ABANDONED',
                            completed_at = CURRENT_TIMESTAMP,
                            error_message = 'Worker lease expired before completion'
                        FROM webhook_events event
                        WHERE attempt.event_id = event.id
                          AND attempt.claim_token = event.claim_token
                          AND attempt.status = 'IN_PROGRESS'
                          AND event.status = 'PROCESSING'
                          AND event.locked_until <= CURRENT_TIMESTAMP
                        """)
                .update();

        jdbcClient.sql("""
                        UPDATE webhook_events
                        SET status = 'FAILED',
                            locked_until = NULL,
                            claim_token = NULL,
                            last_error = 'Maximum attempts reached after worker lease expired'
                        WHERE status = 'PROCESSING'
                          AND locked_until <= CURRENT_TIMESTAMP
                          AND attempt_count >= :maximumAttempts
                        """)
                .param("maximumAttempts", maximumAttempts)
                .update();

        jdbcClient.sql("""
                        UPDATE webhook_events
                        SET status = 'RETRY_SCHEDULED',
                            next_attempt_at = CURRENT_TIMESTAMP,
                            locked_until = NULL,
                            claim_token = NULL,
                            last_error = 'Worker lease expired before completion'
                        WHERE status = 'PROCESSING'
                          AND locked_until <= CURRENT_TIMESTAMP
                          AND attempt_count < :maximumAttempts
                        """)
                .param("maximumAttempts", maximumAttempts)
                .update();
    }

    private void completeAttempt(
            ClaimedWebhookEvent claim,
            String status,
            Integer httpStatus,
            String errorMessage,
            Instant nextAttemptAt
    ) {
        int attemptRows = jdbcClient.sql("""
                        UPDATE webhook_delivery_attempts
                        SET status = :status,
                            completed_at = CURRENT_TIMESTAMP,
                            http_status = :httpStatus,
                            error_message = :errorMessage,
                            next_attempt_at = :nextAttemptAt
                        WHERE event_id = :eventId
                          AND attempt_number = :attemptNumber
                          AND claim_token = :claimToken
                          AND status = 'IN_PROGRESS'
                        """)
                .param("status", status)
                .param("httpStatus", httpStatus)
                .param("errorMessage", errorMessage)
                .param("nextAttemptAt", nextAttemptAt == null ? null : Timestamp.from(nextAttemptAt))
                .param("eventId", claim.eventId())
                .param("attemptNumber", claim.attemptNumber())
                .param("claimToken", claim.claimToken())
                .update();

        if (attemptRows != 1) {
            throw new IllegalStateException("Delivery attempt completion did not update exactly one row");
        }
    }
}
