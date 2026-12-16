
package tn.esprit.energyshare.marketplace.controller;

import tn.esprit.energyshare.marketplace.dto.MatchingResultDTO;
import tn.esprit.energyshare.marketplace.service.EnergyMatchingService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/matching")
public class EnergyMatchingController {

    private final EnergyMatchingService matchingService;

    public EnergyMatchingController(
            EnergyMatchingService matchingService) {
        this.matchingService = matchingService;
    }

    @GetMapping("/requests/{requestId}/offers")
    public ResponseEntity<MatchingResultDTO> findMatches(
            @PathVariable String requestId) {

        return ResponseEntity.ok(
                matchingService.findMatchingOffers(requestId));
    }
}
