package tn.esprit.energyshare.monitoring.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record EnergyReadingRequest(
        @NotBlank @Size(max = 100) String householdId,
        @NotNull LocalDate readingDate,
        @NotNull @DecimalMin("0.0") Double productionKwh,
        @NotNull @DecimalMin("0.0") Double consumptionKwh
) {
}
