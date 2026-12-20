package tn.esprit.energyshare.monitoring.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record EnergyBalanceRequest(
        @NotBlank @Size(max = 100) String householdId,
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd
) {
}
