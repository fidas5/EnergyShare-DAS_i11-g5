package tn.esprit.energyshare.marketplace.service;

import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;

import org.bson.types.Decimal128;

import java.math.BigDecimal;
import java.time.LocalDateTime;

final class MarketplaceRules {
    private MarketplaceRules() {}

    static boolean positive(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }

    static void validateListing(Double quantity, BigDecimal price, String zone,
            LocalDateTime start, LocalDateTime end) {
        if (!positive(quantity)) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("Price must be greater than zero");
        }
        try {
            new Decimal128(price);
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new IllegalArgumentException("Price exceeds the supported range or precision");
        }
        if (zone == null || zone.isBlank()) {
            throw new IllegalArgumentException("Zone is required");
        }
        if (start == null || end == null || !start.isBefore(end) || !end.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Invalid availability period");
        }
        // MongoDB stores dates with millisecond precision.
        if (start.getNano() % 1_000_000 != 0 || end.getNano() % 1_000_000 != 0) {
            throw new IllegalArgumentException("Use at most three fractional digits for dates");
        }
    }

    static boolean available(EnergyOffer offer, LocalDateTime now) {
        return offer.getStatus() == OfferStatus.ACTIVE
                && positive(offer.getQuantityKwh()) && positive(offer.getRemainingKwh())
                && offer.getRemainingKwh() <= offer.getQuantityKwh()
                && Double.isFinite(offer.getConfirmedKwh()) && offer.getConfirmedKwh() >= 0
                && offer.getConfirmedKwh() + offer.getRemainingKwh() <= offer.getQuantityKwh() + 1e-6
                && offer.getSellerHouseholdId() != null && !offer.getSellerHouseholdId().isBlank()
                && offer.getPricePerKwh() != null && offer.getPricePerKwh().signum() > 0
                && offer.getZone() != null && !offer.getZone().isBlank()
                && offer.getStartTime() != null && offer.getEndTime() != null
                && offer.getStartTime().isBefore(offer.getEndTime()) && offer.getEndTime().isAfter(now);
    }

    static boolean open(EnergyRequest request, LocalDateTime now) {
        return (request.getStatus() == RequestStatus.OPEN
                || request.getStatus() == RequestStatus.PARTIALLY_FULFILLED)
                && request.getStartTime() != null && request.getEndTime() != null
                && request.getStartTime().isBefore(request.getEndTime()) && request.getEndTime().isAfter(now)
                && request.getBuyerHouseholdId() != null && !request.getBuyerHouseholdId().isBlank()
                && request.getZone() != null && !request.getZone().isBlank()
                && request.getMaxPrice() != null && request.getMaxPrice().signum() > 0
                && positive(request.getRequestedKwh()) && request.getReservedKwh() != null
                && request.getReservedKwh() >= 0 && request.getReservedKwh() < request.getRequestedKwh();
    }

    static boolean compatible(EnergyOffer offer, EnergyRequest request) {
        return !offer.getSellerHouseholdId().trim().equals(request.getBuyerHouseholdId().trim())
                && offer.getZone().trim().equalsIgnoreCase(request.getZone().trim())
                && offer.getPricePerKwh().compareTo(request.getMaxPrice()) <= 0
                && !offer.getStartTime().isAfter(request.getStartTime())
                && !offer.getEndTime().isBefore(request.getEndTime());
    }

    static BigDecimal remaining(EnergyRequest request) {
        return BigDecimal.valueOf(request.getRequestedKwh())
                .subtract(BigDecimal.valueOf(request.getReservedKwh()));
    }
}
