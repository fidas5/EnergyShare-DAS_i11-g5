package tn.esprit.energyshare.marketplace.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import tn.esprit.energyshare.marketplace.dto.CreateOfferRequest;
import tn.esprit.energyshare.marketplace.dto.UpdateOfferRequest;
import tn.esprit.energyshare.marketplace.entity.EnergyOffer;
import tn.esprit.energyshare.marketplace.service.EnergyOfferService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/offers")
public class EnergyOfferController {

    private final EnergyOfferService service;

    public EnergyOfferController(EnergyOfferService service) {
        this.service = service;
    }

    // POST /api/offers
    @PostMapping
    @PreAuthorize("@marketAccess.member(#request.sellerHouseholdId())")
    public ResponseEntity<EnergyOffer> createOffer(
            @RequestBody CreateOfferRequest request
    ) {
        EnergyOffer offer = service.createOffer(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(offer);
    }

    // GET /api/offers
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<EnergyOffer>> getAllOffers() {
        return ResponseEntity.ok(
                service.getAllOffers()
        );
    }

    @GetMapping("/household/{householdId}")
    @PreAuthorize("@marketAccess.household(#householdId)")
    public List<EnergyOffer> getByHousehold(@PathVariable String householdId) {
        return service.getByHousehold(householdId);
    }

    @GetMapping("/available")
    public List<EnergyOffer> getAvailableOffers(
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) Double minQuantityKwh,
            @RequestParam(required = false) LocalDateTime startTime,
            @RequestParam(required = false) LocalDateTime endTime) {
        return service.getAvailableOffers(zone, maxPrice, minQuantityKwh, startTime, endTime);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@marketAccess.offer(#id)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelOffer(@PathVariable String id) {
        service.cancelOffer(id);
    }

    // GET /api/offers/{id}
    @GetMapping("/{id}")
    @PreAuthorize("@marketAccess.offer(#id)")
    public ResponseEntity<EnergyOffer> getOfferById(
            @PathVariable String id
    ) {
        return ResponseEntity.ok(
                service.getOfferById(id)
        );
    }

    // PUT /api/offers/{id}
    @PutMapping("/{id}")
    @PreAuthorize("@marketAccess.offer(#id)")
    public ResponseEntity<EnergyOffer> updateOffer(
            @PathVariable String id,
            @RequestBody UpdateOfferRequest request
    ) {
        return ResponseEntity.ok(
                service.updateOffer(id, request)
        );
    }
}
