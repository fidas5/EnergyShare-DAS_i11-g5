
package tn.esprit.energyshare.marketplace.service;

import tn.esprit.energyshare.marketplace.dto.CreateReservationRequest;
import tn.esprit.energyshare.marketplace.dto.ReservationTransactionDTO;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.enums.OfferStatus;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.exception.ResourceNotFoundException;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import tn.esprit.energyshare.marketplace.config.MarketAccess;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class EnergyReservationService {

    private static final double EPS = 0.000001;

    @Value("${marketplace.reservation.ttl-minutes:30}")
    private long ttlMinutes = 30;

    private final EnergyReservationRepository repository;
    private final MongoTemplate mongoTemplate;
    private final HouseholdVerificationService households;
    private final EnergyOfferService offers;

    public EnergyReservationService(
            EnergyReservationRepository repository,
            MongoTemplate mongoTemplate, EnergyOfferService offers,
            HouseholdVerificationService households) {
        this.offers = offers;
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
        this.households = households;
    }

    @Transactional
    public EnergyReservation createReservation(
            CreateReservationRequest dto) {

        if (dto.offerId() == null || dto.offerId().isBlank()
                || dto.buyerHouseholdId() == null
                || dto.buyerHouseholdId().isBlank()
                || dto.reservedKwh() == null
                || !Double.isFinite(dto.reservedKwh())
                || dto.reservedKwh() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid reservation data");
        }

        LocalDateTime now = LocalDateTime.now();

        EnergyOffer offer = mongoTemplate.findById(
                dto.offerId().trim(), EnergyOffer.class);

        if (offer == null) {
            throw new ResourceNotFoundException(
                    "Offer not found: " + dto.offerId());
        }

        String buyer = dto.buyerHouseholdId().trim();
        if (offer.getSellerHouseholdId() != null && buyer.equals(offer.getSellerHouseholdId().trim())) {
            throw new IllegalArgumentException(
                    "Cannot reserve your own offer");
        }

        if (!MarketplaceRules.available(offer, now) || dto.reservedKwh() > offer.getRemainingKwh()) {
            throw new IllegalStateException("Offer is not available in this quantity");
        }

        if (ttlMinutes <= 0) {
            throw new IllegalStateException("Reservation duration must be positive");
        }
        LocalDateTime expiresAt = now.plusMinutes(ttlMinutes);
        if (offer.getEndTime().isBefore(expiresAt)) {
            expiresAt = offer.getEndTime();
        }

        households.verifyBuyer(buyer, offer.getZone());
        households.verifySeller(offer.getSellerHouseholdId(), offer.getZone(), offer.getPricePerKwh());

        String requestId = dto.requestId() == null ? null : dto.requestId().trim();

        if (requestId != null && !requestId.isBlank()) {

            EnergyRequest request = mongoTemplate.findById(
                    requestId, EnergyRequest.class);

            if (request == null) {
                throw new ResourceNotFoundException(
                        "Request not found: " + requestId);
            }

            if (!buyer.equals(request.getBuyerHouseholdId())) {
                throw new IllegalArgumentException(
                        "Request belongs to another household");
            }

            if (request.getEndTime() == null || !request.getEndTime().isAfter(now)) {
                throw new IllegalStateException("Request period has expired");
            }
            if (!MarketplaceRules.open(request, now) || !MarketplaceRules.compatible(offer, request)) {
                throw new IllegalStateException("Offer does not match this open request");
            }
            if (request.getEndTime().isBefore(expiresAt)) {
                expiresAt = request.getEndTime();
            }

            Double previous = request.getReservedKwh();
            BigDecimal quantity = BigDecimal.valueOf(dto.reservedKwh());
            int comparison = quantity.compareTo(MarketplaceRules.remaining(request));
            if (comparison > 0) {
                throw new IllegalStateException("Reservation exceeds requested quantity");
            }
            double total = BigDecimal.valueOf(previous).add(quantity).doubleValue();
            RequestStatus newStatus = comparison == 0
                    ? RequestStatus.FULFILLED : RequestStatus.PARTIALLY_FULFILLED;

            // Conditional update prevents stale totals.
            Query requestQuery = new Query(
                    Criteria.where("_id").is(requestId)
                            .and("reservedKwh").is(previous)
                            .and("updatedAt").is(request.getUpdatedAt())
                            .and("endTime").gt(LocalDateTime.now())
                            .and("status").is(request.getStatus())
            );

            // Atomic updates bypass Spring Data's auditing callbacks.
            Update requestUpdate = new Update().currentDate("updatedAt")
                    .set("reservedKwh", total)
                    .set("status", newStatus);

            var result = mongoTemplate.updateFirst(
                    requestQuery, requestUpdate,
                    EnergyRequest.class);

            if (result.getModifiedCount() != 1) {
                throw new IllegalStateException(
                        "Request changed concurrently");
            }
        } else {
            requestId = null;
        }

        // A revised reading can reduce surplus after the offer was published.
        // Any pending request change rolls back with this transaction on failure.
        offers.verifyForReservation(offer);
        if (!expiresAt.isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Reservation expired during surplus verification");
        }

        // Atomically reserve quantity on the offer.
        Query offerQuery = new Query(
                Criteria.where("_id").is(offer.getId())
                        .and("status").is(OfferStatus.ACTIVE)
                        .and("remainingKwh").is(offer.getRemainingKwh())
                        .and("updatedAt").is(offer.getUpdatedAt())
                        .and("endTime").gt(LocalDateTime.now())
        );

        Update offerUpdate = new Update().currentDate("updatedAt")
                .set("remainingKwh", BigDecimal.valueOf(offer.getRemainingKwh())
                        .subtract(BigDecimal.valueOf(dto.reservedKwh())).doubleValue());

        var offerResult = mongoTemplate.updateFirst(
                offerQuery, offerUpdate, EnergyOffer.class);

        if (offerResult.getModifiedCount() != 1) {
            throw new IllegalStateException(
                    "Insufficient available energy");
        }

        EnergyReservation reservation =
                new EnergyReservation();

        reservation.setOfferId(offer.getId());
        reservation.setSellerHouseholdId(offer.getSellerHouseholdId());
        reservation.setPricePerKwh(offer.getPricePerKwh());
        reservation.setRequestId(requestId);
        reservation.setBuyerHouseholdId(buyer);
        reservation.setBuyerSubject(MarketAccess.subject());
        reservation.setSellerSubject(offer.getSellerSubject());
        reservation.setReservedKwh(dto.reservedKwh());
        reservation.setCreatedAt(now);
        reservation.setExpiresAt(expiresAt);
        reservation.setStatus(ReservationStatus.PENDING);

        return repository.save(reservation);
    }

    public EnergyReservation getById(String id) {
        return repository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Reservation not found: " + id));
    }

    public List<EnergyReservation> getAll() {
        return repository.findAll();
    }

    public List<EnergyReservation> getByBuyer(String householdId) {
        return repository.findByBuyerHouseholdId(householdId.trim());
    }

    public List<EnergyReservation> getBySeller(String householdId) {
        return repository.findBySellerHouseholdId(householdId.trim());
    }

    public List<EnergyReservation> getByOffer(String offerId) {
        return repository.findByOfferId(offerId);
    }

    public List<EnergyReservation> getByRequest(String requestId) {
        return repository.findByRequestId(requestId);
    }

    public ReservationTransactionDTO getForTransaction(String id) {
        EnergyReservation r = getById(id);
        if (r.getStatus() != ReservationStatus.PENDING || r.getExpiresAt() == null
                || !r.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Reservation is not available for a transaction");
        }
        if (r.getSellerHouseholdId() == null || r.getPricePerKwh() == null) {
            throw new IllegalStateException("Missing reservation snapshot");
        }
        return new ReservationTransactionDTO(r.getId(), r.getBuyerHouseholdId(),
                r.getSellerHouseholdId(), BigDecimal.valueOf(r.getReservedKwh()),
                r.getPricePerKwh(), r.getStatus(), r.getExpiresAt(),
                r.getBuyerSubject(), r.getSellerSubject());
    }

    @Transactional
    public EnergyReservation confirmReservation(String id) {
        return resolve(id, ReservationStatus.CONFIRMED);
    }

    @Transactional
    public void cancelReservation(String id) {
        resolve(id, ReservationStatus.CANCELLED);
    }

    @Transactional
    public EnergyReservation expireReservation(String id) {
        return resolve(id, ReservationStatus.EXPIRED);
    }

    // Only a TransactionCancelled event can undo an already paid reservation.
    @Transactional
    public void cancelFromTransaction(String id) {
        EnergyReservation r = getById(id);
        if (r.getStatus() == ReservationStatus.CANCELLED || r.getStatus() == ReservationStatus.EXPIRED) return;
        if (r.getStatus() != ReservationStatus.CONFIRMED) {
            resolve(id, ReservationStatus.CANCELLED);
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        var changed = mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(id)
                        .and("status").is(ReservationStatus.CONFIRMED)),
                new Update().set("status", ReservationStatus.CANCELLED).set("resolvedAt", now),
                EnergyReservation.class);
        if (changed.getModifiedCount() != 1) throw new IllegalStateException("Reservation changed concurrently");

        EnergyOffer offer = offers.getOfferById(r.getOfferId());
        double confirmed = offer.getConfirmedKwh() - r.getReservedKwh();
        if (confirmed < -EPS) throw new IllegalStateException("Invalid confirmed quantity");
        Update update = new Update().set("confirmedKwh", Math.max(0, confirmed));
        if (offer.getStatus() == OfferStatus.COMPLETED) {
            update.set("status", offer.getEndTime().isAfter(now) ? OfferStatus.ACTIVE : OfferStatus.EXPIRED);
        }
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(offer.getId())), update, EnergyOffer.class);
        restoreEnergy(r, now);
    }

    private EnergyReservation resolve(String id, ReservationStatus target) {
        EnergyReservation r = getById(id);
        // A repeated delivery of the same event must never move energy twice.
        if (r.getStatus() == target) {
            return r;
        }
        if (r.getStatus() != ReservationStatus.PENDING || r.getExpiresAt() == null) {
            throw new IllegalStateException("Reservation cannot change to " + target);
        }

        LocalDateTime now = LocalDateTime.now();
        boolean expire = target == ReservationStatus.EXPIRED;
        if (expire && r.getExpiresAt().isAfter(now)) {
            throw new IllegalStateException("Reservation has not expired yet");
        }
        if (!expire && !r.getExpiresAt().isAfter(now)) {
            throw new IllegalStateException("Reservation deadline passed. Expire the reservation.");
        }

        Criteria criteria = Criteria.where("_id").is(id)
                .and("status").is(ReservationStatus.PENDING);
        criteria.and("expiresAt").is(r.getExpiresAt());
        var changed = mongoTemplate.updateFirst(Query.query(criteria),
                new Update().set("status", target).set("resolvedAt", now),
                EnergyReservation.class);
        if (changed.getModifiedCount() != 1) {
            throw new IllegalStateException("Reservation changed concurrently");
        }

        if (target == ReservationStatus.CONFIRMED) {
            recordConfirmation(r, now);
        } else {
            restoreEnergy(r, now);
        }
        r.setStatus(target);
        r.setResolvedAt(now);
        return r;
    }

    private void recordConfirmation(EnergyReservation r, LocalDateTime now) {
        // Write the same offer for every confirmation, even for two distinct reservations.
        // The volume was already deducted from remainingKwh at creation.
        EnergyOffer offer = mongoTemplate.findAndModify(
                Query.query(Criteria.where("_id").is(r.getOfferId())
                        .and("status").is(OfferStatus.ACTIVE).and("endTime").gt(now)),
                new Update().inc("confirmedKwh", r.getReservedKwh()).currentDate("updatedAt"),
                FindAndModifyOptions.options().returnNew(true), EnergyOffer.class);
        if (offer == null || offer.getConfirmedKwh() > offer.getQuantityKwh() + EPS) {
            throw new IllegalStateException("Offer cannot accept this confirmation");
        }
        if (offer.getRemainingKwh() == 0.0
                && offer.getConfirmedKwh() >= offer.getQuantityKwh() - EPS
                && !repository.existsByOfferIdAndStatusIn(r.getOfferId(), List.of(ReservationStatus.PENDING))) {
            var closed = mongoTemplate.updateFirst(
                    Query.query(Criteria.where("_id").is(r.getOfferId()).and("status").is(OfferStatus.ACTIVE)),
                    new Update().set("status", OfferStatus.COMPLETED).currentDate("updatedAt"),
                    EnergyOffer.class);
            if (closed.getModifiedCount() != 1) {
                throw new IllegalStateException("Offer changed concurrently");
            }
        }
    }

    private void restoreEnergy(EnergyReservation r, LocalDateTime now) {
        EnergyOffer offer = mongoTemplate.findById(r.getOfferId(), EnergyOffer.class);
        if (offer == null || offer.getRemainingKwh() == null || offer.getQuantityKwh() == null) {
            throw new IllegalStateException("Associated offer is invalid");
        }
        double available = BigDecimal.valueOf(offer.getRemainingKwh())
                .add(BigDecimal.valueOf(r.getReservedKwh())).doubleValue();
        if (available + offer.getConfirmedKwh() > offer.getQuantityKwh() + EPS) {
            throw new IllegalStateException("Inconsistent offer balance");
        }
        var restored = mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(r.getOfferId())
                        .and("remainingKwh").is(offer.getRemainingKwh())),
                new Update().currentDate("updatedAt").set("remainingKwh", available),
                EnergyOffer.class);
        if (restored.getModifiedCount() != 1) {
            throw new IllegalStateException("Associated offer cannot be updated");
        }
        if (r.getRequestId() == null) {
            return;
        }

        EnergyRequest request = mongoTemplate.findById(r.getRequestId(), EnergyRequest.class);
        if (request == null || request.getReservedKwh() == null || request.getEndTime() == null) {
            throw new IllegalStateException("Associated request is invalid");
        }
        double reserved = BigDecimal.valueOf(request.getReservedKwh())
                .subtract(BigDecimal.valueOf(r.getReservedKwh())).doubleValue();
        if (reserved < -EPS) {
            throw new IllegalStateException("Inconsistent reserved quantity");
        }

        RequestStatus status;
        if (request.getStatus() == RequestStatus.CANCELLED) {
            status = RequestStatus.CANCELLED;
        } else if (request.getStatus() == RequestStatus.EXPIRED || !request.getEndTime().isAfter(now)) {
            status = RequestStatus.EXPIRED;
        } else {
            status = reserved <= 0 ? RequestStatus.OPEN : RequestStatus.PARTIALLY_FULFILLED;
        }
        var result = mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(request.getId())
                        .and("reservedKwh").is(request.getReservedKwh())
                        .and("status").is(request.getStatus())),
                new Update().currentDate("updatedAt")
                        .set("reservedKwh", Math.max(0.0, reserved))
                        .set("status", status),
                EnergyRequest.class);
        if (result.getModifiedCount() != 1) {
            throw new IllegalStateException("Request changed concurrently");
        }
    }
}
