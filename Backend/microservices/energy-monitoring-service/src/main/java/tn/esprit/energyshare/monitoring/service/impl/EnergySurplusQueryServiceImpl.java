package tn.esprit.energyshare.monitoring.service.impl;

import org.springframework.stereotype.Service;

import tn.esprit.energyshare.monitoring.service.EnergySurplusQueryService;

import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.energyshare.monitoring.service.EnergyBalanceService;

@Service
public class EnergySurplusQueryServiceImpl
        implements EnergySurplusQueryService {

    private final EnergyBalanceService balances;

    public EnergySurplusQueryServiceImpl(EnergyBalanceService balances) {
        this.balances = balances;
    }

    @Override
    public double calculateAvailableSurplus(
            String householdId,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {

        if (householdId == null || householdId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Household ID is required");
        }

        if (startTime == null || endTime == null
                || !startTime.isBefore(endTime)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid availability period");
        }

        // Daily declarations: count each calendar day touched by [startTime, endTime).
        return balances.internalSurplus(householdId, startTime.toLocalDate(),
                endTime.minusNanos(1).toLocalDate());
    }
}
