package tn.esprit.energyshare.marketplace.service;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import tn.esprit.energyshare.marketplace.dto.CreateRequestDTO;
import tn.esprit.energyshare.marketplace.dto.UpdateRequestDTO;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.enums.RequestStatus;
import tn.esprit.energyshare.marketplace.enums.ReservationStatus;
import tn.esprit.energyshare.marketplace.exception.ResourceNotFoundException;
import tn.esprit.energyshare.marketplace.repository.EnergyRequestRepository;
import tn.esprit.energyshare.marketplace.repository.EnergyReservationRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class EnergyRequestService {

    private final EnergyRequestRepository repository;
    private final EnergyReservationRepository reservations;
    private final MongoTemplate mongoTemplate;

    public EnergyRequestService(EnergyRequestRepository repository,
            EnergyReservationRepository reservations, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.reservations = reservations;
        this.mongoTemplate = mongoTemplate;
    }

    public EnergyRequest createRequest(CreateRequestDTO dto) {
        if (dto.buyerHouseholdId() == null || dto.buyerHouseholdId().isBlank()) {
            throw new IllegalArgumentException("Buyer household ID is required");
        }
        validate(dto.requestedKwh(), dto.maxPrice(), dto.zone(), dto.startTime(), dto.endTime());

        EnergyRequest request = new EnergyRequest();
        request.setBuyerHouseholdId(dto.buyerHouseholdId().trim());
        request.setRequestedKwh(dto.requestedKwh());
        request.setMaxPrice(dto.maxPrice());
        request.setZone(dto.zone().trim());
        request.setStartTime(dto.startTime());
        request.setEndTime(dto.endTime());
        request.setStatus(RequestStatus.OPEN);
        return repository.save(request);
    }

    public List<EnergyRequest> getAllRequests() {
        return repository.findAll();
    }

    public EnergyRequest getRequestById(String id) {
        return repository.findById(id).orElseThrow(() ->
                new ResourceNotFoundException("Energy request not found: " + id));
    }

    public List<EnergyRequest> getRequestsByHousehold(String householdId) {
        if (householdId == null || householdId.isBlank()) {
            throw new IllegalArgumentException("Buyer household ID is required");
        }
        return repository.findByBuyerHouseholdId(householdId);
    }

    public List<EnergyRequest> getAvailableRequests(String zone, Double minRemainingKwh) {
        if (zone != null && zone.isBlank()) {
            throw new IllegalArgumentException("Zone cannot be blank");
        }
        if (minRemainingKwh != null && (!Double.isFinite(minRemainingKwh) || minRemainingKwh <= 0)) {
            throw new IllegalArgumentException("Minimum remaining quantity must be positive");
        }
        LocalDateTime now = LocalDateTime.now();
        return repository.findByStatusInAndEndTimeAfter(
                        List.of(RequestStatus.OPEN, RequestStatus.PARTIALLY_FULFILLED),
                        now).stream()
                .filter(r -> MarketplaceRules.open(r, now))
                .filter(r -> zone == null || zone.trim().equalsIgnoreCase(r.getZone().trim()))
                .filter(r -> minRemainingKwh == null || MarketplaceRules.remaining(r)
                        .compareTo(BigDecimal.valueOf(minRemainingKwh)) >= 0)
                .toList();
    }

    public EnergyRequest updateRequest(String id, UpdateRequestDTO dto) {
        validate(dto.requestedKwh(), dto.maxPrice(), dto.zone(), dto.startTime(), dto.endTime());
        return applyChange(id, new Update()
                .set("requestedKwh", dto.requestedKwh())
                .set("maxPrice", dto.maxPrice())
                .set("zone", dto.zone().trim())
                .set("startTime", dto.startTime())
                .set("endTime", dto.endTime()));
    }

    public void cancelRequest(String id) {
        applyChange(id, new Update().set("status", RequestStatus.CANCELLED));
    }

    private EnergyRequest applyChange(String id, Update update) {
        EnergyRequest request = getRequestById(id);
        if (request.getStatus() != RequestStatus.OPEN || request.getEndTime() == null
                || !request.getEndTime().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Only open, unexpired requests can be changed");
        }
        // Small rounding differences can remain after multiple reservation cancellations.
        Double reserved = request.getReservedKwh();
        if (reserved == null || !Double.isFinite(reserved) || Math.abs(reserved) > 1e-6
                || reservations.existsByRequestIdAndStatusIn(request.getId(),
                        List.of(ReservationStatus.PENDING, ReservationStatus.CONFIRMED))) {
            throw new IllegalStateException("Request has reserved energy or an invalid balance");
        }

        // Reject a competing reservation or edit between the read and the write.
        Query query = Query.query(Criteria.where("_id").is(request.getId())
                .and("status").is(RequestStatus.OPEN)
                .and("endTime").gt(LocalDateTime.now())
                .and("reservedKwh").is(reserved)
                .and("updatedAt").is(request.getUpdatedAt()));
        EnergyRequest result = mongoTemplate.findAndModify(query, update.currentDate("updatedAt"),
                FindAndModifyOptions.options().returnNew(true), EnergyRequest.class);
        if (result == null) {
            throw new IllegalStateException("Request changed or expired. Refresh and retry.");
        }
        return result;
    }

    private void validate(Double quantity, BigDecimal maxPrice, String zone,
            LocalDateTime start, LocalDateTime end) {
        if (quantity == null || !Double.isFinite(quantity) || quantity <= 0) {
            throw new IllegalArgumentException("Requested quantity must be positive");
        }
        if (maxPrice == null || maxPrice.signum() <= 0) {
            throw new IllegalArgumentException("Max price must be positive");
        }
        if (zone == null || zone.isBlank()) {
            throw new IllegalArgumentException("Zone is required");
        }
        if (start == null || end == null || !start.isBefore(end) || !end.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Invalid availability period");
        }
    }
}
