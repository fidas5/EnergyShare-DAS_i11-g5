package tn.esprit.energyshare.marketplace.dto;

import java.math.BigDecimal;

public record MatchingOfferDTO(
        String offerId,
        String sellerHouseholdId,
        BigDecimal pricePerKwh,
        Double availableKwh,
        Double suggestedKwh
) {}
