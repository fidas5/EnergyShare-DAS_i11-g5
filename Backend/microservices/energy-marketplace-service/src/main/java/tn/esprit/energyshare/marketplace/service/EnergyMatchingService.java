
package tn.esprit.energyshare.marketplace.service;

import tn.esprit.energyshare.marketplace.dto.MatchingOfferDTO;
import tn.esprit.energyshare.marketplace.dto.MatchingResultDTO;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.exception.ResourceNotFoundException;
import tn.esprit.energyshare.marketplace.repository.EnergyOfferRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyRequestRepository;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class EnergyMatchingService {

    private final EnergyOfferRepository offerRepository;
    private final EnergyRequestRepository requestRepository;

    public EnergyMatchingService(
            EnergyOfferRepository offerRepository,
            EnergyRequestRepository requestRepository) {
        this.offerRepository = offerRepository;
        this.requestRepository = requestRepository;
    }

    public MatchingResultDTO findMatchingOffers(String requestId) {

        EnergyRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Energy request not found: " + requestId));

        if (request.getStatus() != RequestStatus.OPEN
                && request.getStatus()
                != RequestStatus.PARTIALLY_FULFILLED) {
            throw new IllegalStateException(
                    "Request is not available for matching");
        }

        LocalDateTime now = LocalDateTime.now();

        if (request.getStartTime() == null
                || request.getEndTime() == null
                || !request.getEndTime().isAfter(now)) {
            throw new IllegalStateException(
                    "Request period has expired");
        }

        double requested = request.getRequestedKwh();
        Double reservedValue = request.getReservedKwh();

        if (reservedValue == null) {
            throw new IllegalStateException(
                    "Request needs reservedKwh migration");
        }

        double reserved = reservedValue;
        double remaining = requested - reserved;

        if (remaining <= 0) {
            throw new IllegalStateException(
                    "Request is already fully covered");
        }

        // Retrieve all active compatible offers.
        List<EnergyOffer> offers = offerRepository
                .findByStatus(OfferStatus.ACTIVE)
                .stream()

                // Must have available energy.
                .filter(o ->
                        o.getRemainingKwh() != null
                                && Double.isFinite(o.getRemainingKwh())
                                && o.getRemainingKwh() > 0)

                // Same geographical zone.
                .filter(o ->
                        o.getZone() != null
                                && request.getZone() != null
                                && o.getZone().trim().equalsIgnoreCase(
                                request.getZone().trim()))

                // Price cannot exceed buyer's maximum.
                .filter(o ->
                        o.getPricePerKwh() != null
                                && request.getMaxPrice() != null
                                && o.getPricePerKwh().compareTo(
                                request.getMaxPrice()) <= 0)

                // Offer must cover the requested period.
                .filter(o ->
                        o.getStartTime() != null
                                && o.getEndTime() != null
                                && !o.getStartTime().isAfter(
                                request.getStartTime())
                                && !o.getEndTime().isBefore(
                                request.getEndTime())
                                && o.getEndTime().isAfter(now))

                // Buyer cannot buy from their own household.
                .filter(o ->
                        o.getSellerHouseholdId() != null
                                && !o.getSellerHouseholdId().equals(
                                request.getBuyerHouseholdId()))

                // Suggest cheapest offers first.
                .sorted(Comparator.comparing(
                                EnergyOffer::getPricePerKwh)
                        .thenComparing(EnergyOffer::getId))
                .toList();

        List<MatchingOfferDTO> matches = new ArrayList<>();

        double toCover = remaining;

        for (EnergyOffer offer : offers) {

            if (toCover <= 0.000001) {
                break;
            }

            double suggested = Math.min(
                    offer.getRemainingKwh(), toCover);

            matches.add(new MatchingOfferDTO(
                    offer.getId(),
                    offer.getSellerHouseholdId(),
                    offer.getPricePerKwh(),
                    offer.getRemainingKwh(),
                    suggested
            ));

            toCover -= suggested;
        }

        return new MatchingResultDTO(
                requestId,
                requested,
                reserved,
                remaining,
                remaining - Math.max(0.0, toCover),
                Math.max(0.0, toCover),
                matches
        );
    }
}
