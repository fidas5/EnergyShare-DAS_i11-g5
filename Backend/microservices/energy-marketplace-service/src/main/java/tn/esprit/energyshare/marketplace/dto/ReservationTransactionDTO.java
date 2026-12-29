package tn.esprit.energyshare.marketplace.dto;

import tn.esprit.energyshare.marketplace.enums.ReservationStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ReservationTransactionDTO(
        String id,
        String buyerHouseholdId,
        String sellerHouseholdId,
        BigDecimal energyKwh,
        BigDecimal pricePerKwh,
        ReservationStatus status,
        LocalDateTime expiresAt,
        String buyerSubject,
        String sellerSubject
) {}
