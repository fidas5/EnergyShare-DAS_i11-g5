package com.energyshare.household_service.controller;

import com.energyshare.household_service.service.HouseholdService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HouseholdLookupController {
    private final HouseholdService service;

    public record Summary(Long id, String city, String participationStatus,
                          Boolean willingToShareSurplus, Double minPricePerKwh) {}

    @GetMapping("/api/internal/households/{id}")
    public Summary lookup(@PathVariable Long id) {
        var household = service.findById(id);
        return new Summary(household.getId(), household.getCity(), household.getParticipationStatus().name(),
                household.getWillingToShareSurplus(), household.getMinPricePerKwh());
    }
}
