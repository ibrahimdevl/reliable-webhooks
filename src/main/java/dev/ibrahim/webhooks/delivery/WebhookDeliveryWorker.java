package dev.ibrahim.webhooks.delivery;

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

    public WebhookDeliveryWorker(
            DeliveryStore deliveryStore,
            WebhookDeliveryService deliveryService,
            DeliveryProperties properties
    ) {
        this.deliveryStore = deliveryStore;
        this.deliveryService = deliveryService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${webhooks.delivery.poll-interval:1s}")
    public void poll() {
        try {
            List<ClaimedWebhookEvent> claims = deliveryStore.claimDue(
                    properties.getBatchSize(),
                    properties.getLeaseDuration(),
                    properties.getMaximumAttempts()
            );
            for (ClaimedWebhookEvent claim : claims) {
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                try {
                    deliveryService.deliver(claim);
                } catch (RuntimeException exception) {
                    LOGGER.error("Delivery processing failed for event {}", claim.eventId(), exception);
                }
            }
        } catch (RuntimeException exception) {
            LOGGER.error("Webhook delivery polling failed", exception);
        }
    }
}
