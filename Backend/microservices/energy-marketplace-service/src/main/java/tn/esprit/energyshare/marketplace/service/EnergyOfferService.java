package tn.esprit.energyshare.marketplace.service;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tn.esprit.energyshare.marketplace.dto.CreateOfferRequest;
import tn.esprit.energyshare.marketplace.dto.UpdateOfferRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.exception.ResourceNotFoundException;
import tn.esprit.energyshare.marketplace.repository.EnergyOfferRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class EnergyOfferService {

    // ==========================================
    // DEPENDENCIES
    // ==========================================

    private final EnergyOfferRepository repository;
    private final EnergyReservationRepository reservations;
    private final MongoTemplate mongoTemplate;

    private final MonitoringVerificationService monitoringVerificationService;

    // Constructor injection
    public EnergyOfferService(
            EnergyOfferRepository repository,
            EnergyReservationRepository reservations,
            MongoTemplate mongoTemplate,
            MonitoringVerificationService monitoringVerificationService
    ) {
        this.repository = repository;
        this.reservations = reservations;
        this.mongoTemplate = mongoTemplate;
        this.monitoringVerificationService = monitoringVerificationService;
    }

    // ==========================================
    // CREATE OFFER
    // ==========================================

    @Transactional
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
        String sellerId = request.sellerHouseholdId().trim();
        verifyCapacity(sellerId, null,
                request.quantityKwh(),
                request.startTime(),
                request.endTime()
        );

        // 4. Create EnergyOffer
        EnergyOffer offer = new EnergyOffer();

        offer.setSellerHouseholdId(sellerId);

        offer.setQuantityKwh(
                request.quantityKwh()
        );

        offer.setRemainingKwh(
                request.quantityKwh()
        );

        offer.setPricePerKwh(
                request.pricePerKwh()
        );

        offer.setZone(request.zone().trim());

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

    public List<EnergyOffer> getByHousehold(String householdId) {
        if (householdId == null || householdId.isBlank()) {
            throw new IllegalArgumentException("Seller household ID is required");
        }
        return repository.findBySellerHouseholdId(householdId);
    }

    public List<EnergyOffer> getAvailableOffers(String zone, BigDecimal maxPrice,
            Double minQuantityKwh, LocalDateTime startTime, LocalDateTime endTime) {
        LocalDateTime now = LocalDateTime.now();
        if (zone != null && zone.isBlank()) {
            throw new IllegalArgumentException("Zone cannot be blank");
        }
        if (maxPrice != null && maxPrice.signum() <= 0) {
            throw new IllegalArgumentException("Maximum price must be positive");
        }
        if (minQuantityKwh != null && (!Double.isFinite(minQuantityKwh) || minQuantityKwh <= 0)) {
            throw new IllegalArgumentException("Minimum quantity must be positive");
        }
        if ((startTime == null) != (endTime == null)
                || (startTime != null && (!startTime.isBefore(endTime) || !endTime.isAfter(now)))) {
            throw new IllegalArgumentException("Supply a valid startTime and endTime together");
        }

        // Same coverage rule as matching: the offer must cover the entire requested period.
        return repository.findByStatusAndEndTimeAfterAndRemainingKwhGreaterThan(
                        OfferStatus.ACTIVE, now, 0.0).stream()
                .filter(o -> MarketplaceRules.available(o, now))
                .filter(o -> zone == null || zone.trim().equalsIgnoreCase(o.getZone().trim()))
                .filter(o -> maxPrice == null || o.getPricePerKwh().compareTo(maxPrice) <= 0)
                .filter(o -> minQuantityKwh == null || o.getRemainingKwh() >= minQuantityKwh)
                .filter(o -> startTime == null || (!o.getStartTime().isAfter(startTime)
                        && !o.getEndTime().isBefore(endTime)))
                .toList();
    }

    @Transactional
    public EnergyOffer updateOffer(String id, UpdateOfferRequest request) {
        EnergyOffer offer = getEditableOffer(id);
        validateOffer(request.quantityKwh(), request.pricePerKwh(), request.zone(),
                request.startTime(), request.endTime());
        verifyCapacity(offer.getSellerHouseholdId(), offer.getId(),
                request.quantityKwh(), request.startTime(), request.endTime());

        return applyChange(offer, new Update()
                .set("quantityKwh", request.quantityKwh())
                .set("remainingKwh", request.quantityKwh())
                .set("pricePerKwh", request.pricePerKwh())
                .set("zone", request.zone().trim())
                .set("startTime", request.startTime())
                .set("endTime", request.endTime()));
    }

    private void verifyCapacity(String seller, String replacedId, double quantity,
            LocalDateTime start, LocalDateTime end) {
        // Two new offers have different ids. Force concurrent transactions for one
        // household to write a common document before checking their combined volume.
        mongoTemplate.upsert(Query.query(Criteria.where("_id").is("seller:" + seller)),
                new Update().inc("revision", 1L), "marketplace_seller_revisions");

        LocalDateTime now = LocalDateTime.now();
        Criteria overlap = Criteria.where("sellerHouseholdId").is(seller)
                .and("status").in(OfferStatus.ACTIVE, OfferStatus.COMPLETED)
                .and("startTime").lt(end)
                .and("endTime").gt(start.isAfter(now) ? start : now);
        if (replacedId != null) {
            overlap.and("_id").ne(replacedId);
        }
        Query query = Query.query(overlap);
        query.fields().include("quantityKwh");
        BigDecimal total = BigDecimal.valueOf(quantity);
        for (EnergyOffer existing : mongoTemplate.find(query, EnergyOffer.class)) {
            if (!MarketplaceRules.positive(existing.getQuantityKwh())) {
                throw new IllegalStateException("Invalid quantity on overlapping offer");
            }
            total = total.add(BigDecimal.valueOf(existing.getQuantityKwh()));
        }
        monitoringVerificationService.verifySurplus(seller, total.doubleValue(), start, end);
        if (!end.isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Offer expired during surplus verification");
        }
    }

    public void cancelOffer(String id) {
        applyChange(getEditableOffer(id), new Update().set("status", OfferStatus.CANCELLED));
    }

    private EnergyOffer getEditableOffer(String id) {
        EnergyOffer offer = getOfferById(id);
        if (offer.getStatus() != OfferStatus.ACTIVE || !offer.getEndTime().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Only active, unexpired offers can be changed");
        }
        if (offer.getConfirmedKwh() > 0
                || Math.abs(offer.getQuantityKwh() - offer.getRemainingKwh()) > 1e-6
                || reservations.existsByOfferIdAndStatusIn(offer.getId(),
                        List.of(ReservationStatus.PENDING, ReservationStatus.CONFIRMED))) {
            throw new IllegalStateException("Offer has reserved energy");
        }
        return offer;
    }

    private EnergyOffer applyChange(EnergyOffer offer, Update change) {
        // A reservation may have changed the offer during the call to Monitoring.
        Query query = Query.query(Criteria.where("_id").is(offer.getId())
                .and("status").is(OfferStatus.ACTIVE)
                .and("endTime").gt(LocalDateTime.now())
                .and("remainingKwh").is(offer.getRemainingKwh())
                .and("updatedAt").is(offer.getUpdatedAt()));
        EnergyOffer result = mongoTemplate.findAndModify(query, change.currentDate("updatedAt"),
                FindAndModifyOptions.options().returnNew(true), EnergyOffer.class);
        if (result == null) {
            throw new IllegalStateException("Offer changed or expired. Refresh and retry.");
        }
        return result;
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
