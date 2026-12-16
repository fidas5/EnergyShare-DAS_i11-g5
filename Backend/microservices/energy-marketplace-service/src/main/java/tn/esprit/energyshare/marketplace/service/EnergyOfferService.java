package tn.esprit.energyshare.marketplace.service;

import org.springframework.stereotype.Service;

import tn.esprit.energyshare.marketplace.dto.CreateOfferRequest;
import tn.esprit.energyshare.marketplace.dto.UpdateOfferRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.exception.ResourceNotFoundException;
import tn.esprit.energyshare.marketplace.repository.EnergyOfferRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class EnergyOfferService {

    // ==========================================
    // DEPENDENCIES
    // ==========================================

    private final EnergyOfferRepository repository;

    private final MonitoringVerificationService monitoringVerificationService;

    // Constructor injection
    public EnergyOfferService(
            EnergyOfferRepository repository,
            MonitoringVerificationService monitoringVerificationService
    ) {
        this.repository = repository;
        this.monitoringVerificationService = monitoringVerificationService;
    }

    // ==========================================
    // CREATE OFFER
    // ==========================================

    public EnergyOffer createOffer(CreateOfferRequest request) {

        // 1. Validate offer information
        validateOffer(
                request.quantityKwh(),
                request.pricePerKwh(),
                request.zone(),
                request.startTime(),
                request.endTime()
        );

        // 2. Validate seller household
        if (request.sellerHouseholdId() == null ||
                request.sellerHouseholdId().isBlank()) {

            throw new IllegalArgumentException(
                    "Seller household ID is required"
            );
        }

        // 3. Verify energy surplus through OpenFeign
        // Marketplace -> Eureka -> Monitoring
        monitoringVerificationService.verifySurplus(
                request.sellerHouseholdId(),
                request.quantityKwh(),
                request.startTime(),
                request.endTime()
        );

        // 4. Create EnergyOffer
        EnergyOffer offer = new EnergyOffer();

        offer.setSellerHouseholdId(
                request.sellerHouseholdId()
        );

        offer.setQuantityKwh(
                request.quantityKwh()
        );

        offer.setRemainingKwh(
                request.quantityKwh()
        );

        offer.setPricePerKwh(
                request.pricePerKwh()
        );

        offer.setZone(
                request.zone()
        );

        offer.setStartTime(
                request.startTime()
        );

        offer.setEndTime(
                request.endTime()
        );

        offer.setStatus(OfferStatus.ACTIVE);

        // 5. Save in MongoDB
        return repository.save(offer);
    }

    // ==========================================
    // GET ALL OFFERS
    // ==========================================

    public List<EnergyOffer> getAllOffers() {

        return repository.findAll();
    }

    // ==========================================
    // GET OFFER BY ID
    // ==========================================

    public EnergyOffer getOfferById(String id) {

        return repository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Offer not found: " + id
                        )
                );
    }

    // ==========================================
    // UPDATE OFFER
    // ==========================================

    public EnergyOffer updateOffer(
            String id,
            UpdateOfferRequest request
    ) {

        // 1. Find existing offer
        EnergyOffer offer = getOfferById(id);

        // 2. Check offer status
        if (offer.getStatus() != OfferStatus.ACTIVE) {

            throw new IllegalStateException(
                    "Only active offers can be modified"
            );
        }

        // 3. Validate new information
        validateOffer(
                request.quantityKwh(),
                request.pricePerKwh(),
                request.zone(),
                request.startTime(),
                request.endTime()
        );

        // 4. Prevent modification if energy is reserved
        if (Double.compare(
                offer.getQuantityKwh(),
                offer.getRemainingKwh()
        ) != 0) {

            throw new IllegalStateException(
                    "Offer has reserved energy"
            );
        }

        // 5. Verify updated quantity with Monitoring
        monitoringVerificationService.verifySurplus(
                offer.getSellerHouseholdId(),
                request.quantityKwh(),
                request.startTime(),
                request.endTime()
        );

        // 6. Update offer fields
        offer.setQuantityKwh(
                request.quantityKwh()
        );

        offer.setRemainingKwh(
                request.quantityKwh()
        );

        offer.setPricePerKwh(
                request.pricePerKwh()
        );

        offer.setZone(
                request.zone()
        );

        offer.setStartTime(
                request.startTime()
        );

        offer.setEndTime(
                request.endTime()
        );

        // 7. Save updated offer
        return repository.save(offer);
    }

    // ==========================================
    // BUSINESS VALIDATION
    // ==========================================

    private void validateOffer(
            Double quantity,
            BigDecimal price,
            String zone,
            LocalDateTime start,
            LocalDateTime end
    ) {

        // Quantity validation
        if (quantity == null ||
                !Double.isFinite(quantity) ||
                quantity <= 0) {

            throw new IllegalArgumentException(
                    "Quantity must be greater than zero"
            );
        }

        // Price validation
        if (price == null ||
                price.compareTo(BigDecimal.ZERO) <= 0) {

            throw new IllegalArgumentException(
                    "Price must be greater than zero"
            );
        }

        // Zone validation
        if (zone == null || zone.isBlank()) {

            throw new IllegalArgumentException(
                    "Zone is required"
            );
        }

        // Period validation
        if (start == null ||
                end == null ||
                !start.isBefore(end)) {

            throw new IllegalArgumentException(
                    "Invalid availability period"
            );
        }

        // End time must be in the future
        if (!end.isAfter(LocalDateTime.now())) {

            throw new IllegalArgumentException(
                    "Offer end time must be in the future"
            );
        }
    }
}
