package tn.esprit.energyshare.monitoring.dto;

import jakarta.validation.constraints.NotBlank;

public record EnergyAlertStatusRequest(@NotBlank String status) {
}
