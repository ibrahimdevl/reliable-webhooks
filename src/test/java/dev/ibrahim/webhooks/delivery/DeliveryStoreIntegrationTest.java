package dev.ibrahim.webhooks.delivery;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "webhooks.delivery.enabled=false",
        "webhooks.api-security.pepper=test-pepper-that-is-at-least-32-characters"
})
@Testcontainers(disabledWithoutDocker = true)
class DeliveryStoreIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private DeliveryStore deliveryStore;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanDatabase() {
        jdbcClient.sql("DELETE FROM webhook_delivery_attempts").update();
        jdbcClient.sql("DELETE FROM webhook_events").update();
        jdbcClient.sql("DELETE FROM webhook_endpoints").update();
    }

    @Test
    void claimsDueEventAndCreatesInProgressAttempt() {
        UUID eventId = insertDueEvent();

        List<ClaimedWebhookEvent> claims = deliveryStore.claimDue(5, Duration.ofMinutes(1), 5);

        assertThat(claims).singleElement().satisfies(claim -> {
            assertThat(claim.eventId()).isEqualTo(eventId);
            assertThat(claim.attemptNumber()).isEqualTo(1);
            assertThat(claim.targetUrl()).isEqualTo("https://example.com/webhook");
        });
        assertThat(eventStatus(eventId)).isEqualTo("PROCESSING");
        assertThat(attemptCount(eventId)).isEqualTo(1);
        assertThat(attemptStatus(eventId)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void staleClaimCannotOverwriteCurrentDelivery() {
        UUID eventId = insertDueEvent();
        ClaimedWebhookEvent claim = deliveryStore.claimDue(1, Duration.ofMinutes(1), 5).getFirst();
        ClaimedWebhookEvent staleClaim = new ClaimedWebhookEvent(
                claim.eventId(),
                claim.endpointId(),
                claim.eventType(),
                claim.payloadJson(),
                claim.eventCreatedAt(),
                claim.attemptNumber(),
                UUID.randomUUID(),
                claim.targetUrl(),
                claim.signingSecret(),
                claim.endpointActive()
        );

        assertThat(deliveryStore.markDelivered(staleClaim, 204)).isFalse();
        assertThat(eventStatus(eventId)).isEqualTo("PROCESSING");

        assertThat(deliveryStore.markDelivered(claim, 204)).isTrue();
        assertThat(eventStatus(eventId)).isEqualTo("DELIVERED");
        assertThat(attemptStatus(eventId)).isEqualTo("SUCCEEDED");
    }

    @Test
    void schedulesRetryAndCompletesAttemptTogether() {
        UUID eventId = insertDueEvent();
        ClaimedWebhookEvent claim = deliveryStore.claimDue(1, Duration.ofMinutes(1), 5).getFirst();

        boolean updated = deliveryStore.scheduleRetry(
                claim,
                503,
                "Webhook endpoint returned HTTP 503",
                Duration.ofSeconds(30)
        );

        assertThat(updated).isTrue();
        assertThat(eventStatus(eventId)).isEqualTo("RETRY_SCHEDULED");
        assertThat(attemptStatus(eventId)).isEqualTo("RETRY_SCHEDULED");
        assertThat(jdbcClient.sql("""
                        SELECT COUNT(*)
                        FROM webhook_events
                        WHERE id = :eventId
                          AND next_attempt_at > CURRENT_TIMESTAMP
                          AND last_error = 'Webhook endpoint returned HTTP 503'
                        """)
                .param("eventId", eventId)
                .query(Integer.class)
                .single()).isEqualTo(1);
    }

    @Test
    void recoversExpiredLeaseAndCreatesANewAttempt() {
        UUID eventId = insertDueEvent();
        deliveryStore.claimDue(1, Duration.ofMinutes(1), 5);
        jdbcClient.sql("""
                        UPDATE webhook_events
                        SET locked_until = CURRENT_TIMESTAMP - INTERVAL '1 second'
                        WHERE id = :eventId
                        """)
                .param("eventId", eventId)
                .update();

        List<ClaimedWebhookEvent> recovered = deliveryStore.claimDue(1, Duration.ofMinutes(1), 5);

        assertThat(recovered).singleElement().satisfies(claim -> {
            assertThat(claim.eventId()).isEqualTo(eventId);
            assertThat(claim.attemptNumber()).isEqualTo(2);
        });
        assertThat(attemptCount(eventId)).isEqualTo(2);
        assertThat(jdbcClient.sql("""
                        SELECT status
                        FROM webhook_delivery_attempts
                        WHERE event_id = :eventId
                        ORDER BY attempt_number
                        """)
                .param("eventId", eventId)
                .query(String.class)
                .list()).containsExactly("ABANDONED", "IN_PROGRESS");
    }

    @Test
    void concurrentWorkersClaimDisjointEvents() throws Exception {
        Set<UUID> expectedEventIds = Set.of(
                insertDueEvent(),
                insertDueEvent(),
                insertDueEvent(),
                insertDueEvent()
        );
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        CyclicBarrier startBarrier = new CyclicBarrier(2);
        CountDownLatch bothClaimed = new CountDownLatch(2);
        CountDownLatch releaseTransactions = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<List<ClaimedWebhookEvent>> first = executor.submit(() -> transactionTemplate.execute(status -> {
                await(startBarrier);
                List<ClaimedWebhookEvent> claims = deliveryStore.claimDue(2, Duration.ofMinutes(1), 5);
                bothClaimed.countDown();
                await(releaseTransactions);
                return claims;
            }));
            Future<List<ClaimedWebhookEvent>> second = executor.submit(() -> transactionTemplate.execute(status -> {
                await(startBarrier);
                List<ClaimedWebhookEvent> claims = deliveryStore.claimDue(2, Duration.ofMinutes(1), 5);
                bothClaimed.countDown();
                await(releaseTransactions);
                return claims;
            }));

            assertThat(bothClaimed.await(10, TimeUnit.SECONDS)).isTrue();
            releaseTransactions.countDown();

            List<ClaimedWebhookEvent> firstClaims = first.get(10, TimeUnit.SECONDS);
            List<ClaimedWebhookEvent> secondClaims = second.get(10, TimeUnit.SECONDS);
            Set<UUID> firstIds = eventIds(firstClaims);
            Set<UUID> secondIds = eventIds(secondClaims);

            assertThat(firstIds).hasSize(2);
            assertThat(secondIds).hasSize(2);
            assertThat(firstIds).doesNotContainAnyElementsOf(secondIds);
            Set<UUID> allClaimedIds = new HashSet<>(firstIds);
            allClaimedIds.addAll(secondIds);
            assertThat(allClaimedIds).isEqualTo(expectedEventIds);
            assertThat(firstClaims).extracting(ClaimedWebhookEvent::claimToken).containsOnly(firstClaims.getFirst().claimToken());
            assertThat(secondClaims).extracting(ClaimedWebhookEvent::claimToken).containsOnly(secondClaims.getFirst().claimToken());
            assertThat(firstClaims.getFirst().claimToken()).isNotEqualTo(secondClaims.getFirst().claimToken());
            assertThat(jdbcClient.sql("""
                            SELECT COUNT(*)
                            FROM webhook_events
                            WHERE status = 'PROCESSING' AND attempt_count = 1
                            """)
                    .query(Integer.class)
                    .single()).isEqualTo(4);
            assertThat(jdbcClient.sql("""
                            SELECT COUNT(*)
                            FROM webhook_delivery_attempts
                            WHERE status = 'IN_PROGRESS'
                            """)
                    .query(Integer.class)
                    .single()).isEqualTo(4);
        } finally {
            releaseTransactions.countDown();
            executor.shutdownNow();
        }
    }

    private UUID insertDueEvent() {
        UUID endpointId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        jdbcClient.sql("""
                        INSERT INTO webhook_endpoints (
                            id, project_id, name, target_url, signing_secret, active, created_at
                        ) VALUES (
                            :id, '00000000-0000-0000-0000-000000000001',
                            'Test endpoint', 'https://example.com/webhook',
                            'c2VjcmV0LWtleQ', true, CURRENT_TIMESTAMP
                        )
                        """)
                .param("id", endpointId)
                .update();
        jdbcClient.sql("""
                        INSERT INTO webhook_events (
                            id, project_id, endpoint_id, event_type, payload, status, created_at,
                            attempt_count, next_attempt_at
                        ) VALUES (
                            :id, '00000000-0000-0000-0000-000000000001', :endpointId,
                            'order.created', CAST(:payload AS jsonb),
                            'PENDING', CURRENT_TIMESTAMP, 0, CURRENT_TIMESTAMP
                        )
                        """)
                .param("id", eventId)
                .param("endpointId", endpointId)
                .param("payload", "{\"orderId\":\"ORD-123\"}")
                .update();
        return eventId;
    }

    private String eventStatus(UUID eventId) {
        return jdbcClient.sql("SELECT status FROM webhook_events WHERE id = :eventId")
                .param("eventId", eventId)
                .query(String.class)
                .single();
    }

    private int attemptCount(UUID eventId) {
        return jdbcClient.sql("SELECT attempt_count FROM webhook_events WHERE id = :eventId")
                .param("eventId", eventId)
                .query(Integer.class)
                .single();
    }

    private String attemptStatus(UUID eventId) {
        return jdbcClient.sql("""
                        SELECT status
                        FROM webhook_delivery_attempts
                        WHERE event_id = :eventId
                        """)
                .param("eventId", eventId)
                .query(String.class)
                .single();
    }

    private Set<UUID> eventIds(List<ClaimedWebhookEvent> claims) {
        Set<UUID> ids = new HashSet<>();
        claims.forEach(claim -> ids.add(claim.eventId()));
        return ids;
    }

    private void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException("Timed out waiting for concurrent workers", exception);
        }
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to release transactions");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for concurrent workers", exception);
        }
    }
}
