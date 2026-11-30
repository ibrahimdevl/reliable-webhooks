package dev.ibrahim.webhooks.delivery.dto;

import dev.ibrahim.webhooks.delivery.DeliveryAttempt;
import dev.ibrahim.webhooks.delivery.DeliveryAttemptStatus;

import java.time.Instant;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        int attemptNumber,
        DeliveryAttemptStatus status,
        Instant startedAt,
        Instant completedAt,
        Integer httpStatus,
        String errorMessage,
        Instant nextAttemptAt
) {
    public static DeliveryAttemptResponse from(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.getId(),
                attempt.getAttemptNumber(),
                attempt.getStatus(),
                attempt.getStartedAt(),
                attempt.getCompletedAt(),
                attempt.getHttpStatus(),
                attempt.getErrorMessage(),
                attempt.getNextAttemptAt()
        );
    }
}
