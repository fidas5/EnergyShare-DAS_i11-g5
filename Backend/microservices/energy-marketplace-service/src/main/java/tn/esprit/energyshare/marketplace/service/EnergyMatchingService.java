package tn.esprit.energyshare.marketplace.service;

import tn.esprit.energyshare.marketplace.dto.MatchingOfferDTO;
import tn.esprit.energyshare.marketplace.dto.MatchingResultDTO;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.exception.ResourceNotFoundException;
import tn.esprit.energyshare.marketplace.repository.EnergyOfferRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyRequestRepository;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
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

        LocalDateTime now = LocalDateTime.now();
        if (!MarketplaceRules.open(request, now)) {
            throw new IllegalStateException("Request is not available for matching");
        }

        List<EnergyOffer> offers = offerRepository
                .findByStatusAndEndTimeAfterAndRemainingKwhGreaterThan(OfferStatus.ACTIVE, now, 0)
                .stream()
                .filter(offer -> MarketplaceRules.available(offer, now))
                .filter(offer -> MarketplaceRules.compatible(offer, request))
                .sorted(Comparator.comparing(EnergyOffer::getPricePerKwh)
                        .thenComparing(EnergyOffer::getId))
                .toList();

        BigDecimal needed = MarketplaceRules.remaining(request);
        BigDecimal missing = needed;
        BigDecimal estimatedTotal = BigDecimal.ZERO;
        List<MatchingOfferDTO> matches = new ArrayList<>();
        for (EnergyOffer offer : offers) {
            if (missing.signum() == 0) {
                break;
            }
            BigDecimal suggested = BigDecimal.valueOf(offer.getRemainingKwh()).min(missing);
            matches.add(new MatchingOfferDTO(offer.getId(), offer.getSellerHouseholdId(),
                    offer.getPricePerKwh(), offer.getRemainingKwh(), suggested.doubleValue()));
            missing = missing.subtract(suggested);
            estimatedTotal = estimatedTotal.add(offer.getPricePerKwh().multiply(suggested));
        }

        return new MatchingResultDTO(requestId, request.getRequestedKwh(), request.getReservedKwh(),
                needed.doubleValue(), needed.subtract(missing).doubleValue(), missing.doubleValue(),
                estimatedTotal, missing.signum() == 0, matches);
    }
}
