package tn.esprit.energyshare.marketplace.messaging;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionEvent(
        String eventType,
        Long transactionId,
        String reservationId,
        String buyerId,
        String sellerId,
        BigDecimal energyKwh,
        BigDecimal totalAmount,
        String status,
        Instant occurredAt
) {
}