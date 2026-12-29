package com.energyshare.transaction_service.client;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Contrat réel renvoyé par Marketplace :
 * GET /api/reservations/{id}/transaction
 */
public record ReservationDto(
        String id,
        String buyerHouseholdId,
        String sellerHouseholdId,
        BigDecimal energyKwh,
        BigDecimal pricePerKwh,
        String status,
        LocalDateTime expiresAt,
        String buyerSubject,
        String sellerSubject
) {
}