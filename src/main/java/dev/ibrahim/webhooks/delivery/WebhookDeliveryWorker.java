package dev.ibrahim.webhooks.delivery;

import dev.ibrahim.webhooks.observability.WebhookDeliveryTelemetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(
        prefix = "webhooks.delivery",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class WebhookDeliveryWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebhookDeliveryWorker.class);

    private final DeliveryStore deliveryStore;
    private final WebhookDeliveryService deliveryService;
    private final DeliveryProperties properties;
    private final WebhookDeliveryTelemetry telemetry;

    public WebhookDeliveryWorker(
            DeliveryStore deliveryStore,
            WebhookDeliveryService deliveryService,
            DeliveryProperties properties,
            WebhookDeliveryTelemetry telemetry
    ) {
        this.deliveryStore = deliveryStore;
        this.deliveryService = deliveryService;
        this.properties = properties;
        this.telemetry = telemetry;
    }

    @Scheduled(fixedDelayString = "${webhooks.delivery.poll-interval:1s}")
    public void poll() {
        try (WebhookDeliveryTelemetry.Poll poll = telemetry.startPoll()) {
            try {
                List<ClaimedWebhookEvent> claims = deliveryStore.claimDue(
                        properties.getBatchSize(),
                        properties.getLeaseDuration(),
                        properties.getMaximumAttempts()
                );
                telemetry.recordClaimed(claims.size());
                if (!claims.isEmpty()) {
                    LOGGER.atInfo()
                            .addKeyValue("claim_count", claims.size())
                            .log("Claimed webhook events for delivery");
                }
                for (ClaimedWebhookEvent claim : claims) {
                    if (Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    try {
                        deliveryService.deliver(claim);
                    } catch (RuntimeException exception) {
                        LOGGER.atError()
                                .addKeyValue("event_id", claim.eventId())
                                .addKeyValue("attempt_number", claim.attemptNumber())
                                .addKeyValue("exception_type", exception.getClass().getName())
                                .log("Delivery processing failed");
                    }
                }
            } catch (RuntimeException exception) {
                poll.error(exception);
                LOGGER.atError()
                        .addKeyValue("exception_type", exception.getClass().getName())
                        .log("Webhook delivery polling failed");
            }
        }
    }
}
