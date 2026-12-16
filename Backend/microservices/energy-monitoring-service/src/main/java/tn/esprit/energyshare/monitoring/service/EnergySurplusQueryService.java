package tn.esprit.energyshare.monitoring.service;

import java.time.LocalDateTime;

public interface EnergySurplusQueryService {

    double calculateAvailableSurplus(
            String householdId,
            LocalDateTime startTime,
            LocalDateTime endTime
    );
}
