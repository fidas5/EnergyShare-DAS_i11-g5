package tn.esprit.energyshare.monitoring.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EnergyAlertRequest(
        @NotBlank @Size(max = 100) String householdId,
        @NotBlank @Size(max = 50) String alertType,
        @NotBlank @Size(max = 1000) String message,
        @NotBlank @Size(max = 20) String severity,
        @Size(max = 20) String status
) {
}



