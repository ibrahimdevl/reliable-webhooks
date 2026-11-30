package dev.ibrahim.webhooks.delivery;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {

    @Query("""
            SELECT attempt
            FROM DeliveryAttempt attempt
            WHERE attempt.eventId IN (
                SELECT event.id
                FROM WebhookEvent event
                WHERE event.id = :eventId AND event.projectId = :projectId
            )
            ORDER BY attempt.attemptNumber ASC
            """)
    List<DeliveryAttempt> findForProjectEvent(
            @Param("projectId") UUID projectId,
            @Param("eventId") UUID eventId
    );
}
