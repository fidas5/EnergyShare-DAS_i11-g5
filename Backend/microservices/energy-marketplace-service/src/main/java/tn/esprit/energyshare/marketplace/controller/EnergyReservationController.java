package tn.esprit.energyshare.marketplace.controller;

import tn.esprit.energyshare.marketplace.dto.CreateReservationRequest;
import tn.esprit.energyshare.marketplace.dto.ReservationTransactionDTO;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;

@RestController
@RequestMapping("/api/reservations")
public class EnergyReservationController {

    private final EnergyReservationService service;

    public EnergyReservationController(
            EnergyReservationService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("@marketAccess.member(#request.buyerHouseholdId())")
    public ResponseEntity<EnergyReservation> create(
            @RequestBody CreateReservationRequest request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.createReservation(request));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<EnergyReservation>> getAll() {
        return ResponseEntity.ok(service.getAll());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@marketAccess.reservation(#id)")
    public ResponseEntity<EnergyReservation> getById(
            @PathVariable String id) {

        return ResponseEntity.ok(service.getById(id));
    }

    @GetMapping("/household/{householdId}")
    @PreAuthorize("@marketAccess.household(#householdId)")
    public List<EnergyReservation> byBuyer(@PathVariable String householdId) {
        return service.getByBuyer(householdId);
    }

    @GetMapping("/seller/{householdId}")
    @PreAuthorize("@marketAccess.household(#householdId)")
    public List<EnergyReservation> bySeller(@PathVariable String householdId) {
        return service.getBySeller(householdId);
    }

    @GetMapping("/offer/{offerId}")
    @PreAuthorize("@marketAccess.offer(#offerId)")
    public List<EnergyReservation> byOffer(@PathVariable String offerId) {
        return service.getByOffer(offerId);
    }

    @GetMapping("/request/{requestId}")
    @PreAuthorize("@marketAccess.request(#requestId)")
    public List<EnergyReservation> byRequest(@PathVariable String requestId) {
        return service.getByRequest(requestId);
    }

    @GetMapping("/{id}/transaction")
    @PreAuthorize("@marketAccess.buyer(#id)")
    public ReservationTransactionDTO forTransaction(@PathVariable String id) {
        return service.getForTransaction(id);
    }

    @PatchMapping("/{id}/expire")
    public EnergyReservation expire(@PathVariable String id) {
        return service.expireReservation(id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@marketAccess.buyer(#id)")
    public ResponseEntity<Void> cancel(
            @PathVariable String id) {

        service.cancelReservation(id);
        return ResponseEntity.noContent().build();
    }
}
