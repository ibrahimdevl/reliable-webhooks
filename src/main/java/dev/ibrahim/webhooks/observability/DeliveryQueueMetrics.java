package dev.ibrahim.webhooks.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

@Component
public class DeliveryQueueMetrics {

    private static final Logger LOGGER = LoggerFactory.getLogger(DeliveryQueueMetrics.class);

    private final JdbcClient jdbcClient;
    private final AtomicLong ready = new AtomicLong();
    private final AtomicLong processing = new AtomicLong();
    private final AtomicLong expiredLeases = new AtomicLong();
    private final AtomicLong oldestReadyAgeSeconds = new AtomicLong();

    public DeliveryQueueMetrics(JdbcClient jdbcClient, MeterRegistry meterRegistry) {
        this.jdbcClient = jdbcClient;
        Gauge.builder("webhooks.delivery.queue.depth", ready, AtomicLong::get)
                .description("Current webhook delivery queue depth")
                .tag("state", "ready")
                .register(meterRegistry);
        Gauge.builder("webhooks.delivery.queue.depth", processing, AtomicLong::get)
                .description("Current webhook delivery queue depth")
                .tag("state", "processing")
                .register(meterRegistry);
        Gauge.builder("webhooks.delivery.expired.leases", expiredLeases, AtomicLong::get)
                .description("Current number of expired delivery leases")
                .register(meterRegistry);
        Gauge.builder("webhooks.delivery.queue.oldest.age", oldestReadyAgeSeconds, AtomicLong::get)
                .description("Age in seconds of the oldest ready webhook event")
                .tag("state", "ready")
                .baseUnit("seconds")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${webhooks.observability.queue-refresh-interval:10s}")
    public void refresh() {
        try {
            QueueSnapshot snapshot = jdbcClient.sql("""
                            SELECT
                                COUNT(*) FILTER (
                                    WHERE status IN ('PENDING', 'RETRY_SCHEDULED')
                                      AND next_attempt_at <= CURRENT_TIMESTAMP
                                ) AS ready,
                                COUNT(*) FILTER (WHERE status = 'PROCESSING') AS processing,
                                COUNT(*) FILTER (
                                    WHERE status = 'PROCESSING'
                                      AND locked_until <= CURRENT_TIMESTAMP
                                ) AS expired_leases,
                                COALESCE(EXTRACT(EPOCH FROM (
                                    CURRENT_TIMESTAMP - MIN(created_at) FILTER (
                                        WHERE status IN ('PENDING', 'RETRY_SCHEDULED')
                                          AND next_attempt_at <= CURRENT_TIMESTAMP
                                    )
                                )), 0)::BIGINT AS oldest_ready_age_seconds
                            FROM webhook_events
                            """)
                    .query((resultSet, rowNumber) -> new QueueSnapshot(
                            resultSet.getLong("ready"),
                            resultSet.getLong("processing"),
                            resultSet.getLong("expired_leases"),
                            resultSet.getLong("oldest_ready_age_seconds")
                    ))
                    .single();
            ready.set(snapshot.ready());
            processing.set(snapshot.processing());
            expiredLeases.set(snapshot.expiredLeases());
            oldestReadyAgeSeconds.set(snapshot.oldestReadyAgeSeconds());
        } catch (RuntimeException exception) {
            LOGGER.atWarn()
                    .addKeyValue("exception_type", exception.getClass().getName())
                    .log("Could not refresh delivery queue metrics");
        }
    }

    private record QueueSnapshot(
            long ready,
            long processing,
            long expiredLeases,
            long oldestReadyAgeSeconds
    ) {
    }
}
