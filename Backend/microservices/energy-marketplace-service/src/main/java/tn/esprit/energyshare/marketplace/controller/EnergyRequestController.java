package tn.esprit.energyshare.marketplace.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import tn.esprit.energyshare.marketplace.dto.CreateRequestDTO;
import tn.esprit.energyshare.marketplace.dto.UpdateRequestDTO;
import tn.esprit.energyshare.marketplace.entity.EnergyRequest;
import tn.esprit.energyshare.marketplace.service.EnergyRequestService;

import java.util.List;

@RestController
@RequestMapping("/api/requests")
public class EnergyRequestController {

    private final EnergyRequestService service;

    public EnergyRequestController(EnergyRequestService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("@marketAccess.member(#dto.buyerHouseholdId())")
    public ResponseEntity<EnergyRequest> create(
            @RequestBody CreateRequestDTO dto) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.createRequest(dto));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<EnergyRequest>> getAll() {
        return ResponseEntity.ok(service.getAllRequests());
    }

    @GetMapping("/available")
    public List<EnergyRequest> available(
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) Double minRemainingKwh) {
        return service.getAvailableRequests(zone, minRemainingKwh);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@marketAccess.request(#id)")
    public EnergyRequest update(@PathVariable String id, @RequestBody UpdateRequestDTO dto) {
        return service.updateRequest(id, dto);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@marketAccess.request(#id)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String id) {
        service.cancelRequest(id);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@marketAccess.request(#id)")
    public ResponseEntity<EnergyRequest> getById(
            @PathVariable String id) {

        return ResponseEntity.ok(service.getRequestById(id));
    }

    @GetMapping("/household/{householdId}")
    @PreAuthorize("@marketAccess.household(#householdId)")
    public ResponseEntity<List<EnergyRequest>> getByHousehold(
            @PathVariable String householdId) {

        return ResponseEntity.ok(
                service.getRequestsByHousehold(householdId)
        );
    }
}
