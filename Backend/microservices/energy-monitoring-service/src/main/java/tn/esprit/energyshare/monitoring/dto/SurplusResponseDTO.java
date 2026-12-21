package tn.esprit.energyshare.monitoring.dto;

import java.time.LocalDateTime;

public record SurplusResponseDTO(
        String householdId,
        Double surplusKwh,
        LocalDateTime startTime,
        LocalDateTime endTime
) {}
