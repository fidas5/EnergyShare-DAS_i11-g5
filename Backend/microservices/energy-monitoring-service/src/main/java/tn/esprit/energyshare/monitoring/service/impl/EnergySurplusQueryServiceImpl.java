package tn.esprit.energyshare.monitoring.service.impl;

import org.springframework.stereotype.Service;

import tn.esprit.energyshare.monitoring.service.EnergySurplusQueryService;

import java.time.LocalDateTime;

@Service
public class EnergySurplusQueryServiceImpl
        implements EnergySurplusQueryService {

    @Override
    public double calculateAvailableSurplus(
            String householdId,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {

        if (householdId == null || householdId.isBlank()) {
            throw new IllegalArgumentException(
                    "Household ID is required");
        }

        if (startTime == null || endTime == null
                || !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException(
                    "Invalid availability period");
        }

        // TEMPORARY MOCK FOR OPENFEIGN TESTING ONLY.
        // Must be replaced by a real PostgreSQL calculation.
        return 5.0;
    }
}
