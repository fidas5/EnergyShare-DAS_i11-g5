package tn.esprit.energyshare.monitoring.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import java.time.LocalDate;

public record EnergyReadingRequest(
        @NotBlank @Size(max = 100) String householdId,
        @NotNull LocalDate readingDate,
        @NotNull @DecimalMin("0.0") Double productionKwh,
        @NotNull @DecimalMin("0.0") Double consumptionKwh
) {
    public EnergyReadingRequest {
        if (householdId != null) householdId = householdId.trim();
    }

    @JsonIgnore
    @AssertTrue(message = "Energy values must be finite")
    public boolean isEnergyFinite() {
        return (productionKwh == null || Double.isFinite(productionKwh))
                && (consumptionKwh == null || Double.isFinite(consumptionKwh));
    }
}
