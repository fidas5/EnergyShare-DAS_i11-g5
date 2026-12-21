
package tn.esprit.energyshare.monitoring.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import tn.esprit.energyshare.monitoring.dto.SurplusResponseDTO;
import tn.esprit.energyshare.monitoring.service.EnergySurplusQueryService;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/internal/energy")
public class InternalEnergyController {

    private final EnergySurplusQueryService surplusService;

    public InternalEnergyController(
            EnergySurplusQueryService surplusService) {
        this.surplusService = surplusService;
    }

    @GetMapping("/surplus")
    public ResponseEntity<SurplusResponseDTO> getSurplus(

            @RequestParam String householdId,

            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            LocalDateTime startTime,

            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            LocalDateTime endTime
    ) {

        if (householdId == null || householdId.isBlank()) {
            throw new IllegalArgumentException(
                    "Household ID is required");
        }

        if (startTime == null || endTime == null
                || !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException(
                    "Invalid energy period");
        }

        double surplus = surplusService.calculateAvailableSurplus(
                householdId,
                startTime,
                endTime
        );

        if (!Double.isFinite(surplus) || surplus < 0) {
            throw new IllegalStateException(
                    "Invalid surplus returned by monitoring");
        }

        return ResponseEntity.ok(
                new SurplusResponseDTO(
                        householdId,
                        surplus,
                        startTime,
                        endTime
                )
        );
    }
}
