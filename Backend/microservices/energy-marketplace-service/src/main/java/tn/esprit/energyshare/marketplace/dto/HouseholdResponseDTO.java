package tn.esprit.energyshare.marketplace.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HouseholdResponseDTO(Long id, String city, String participationStatus,
                                   Boolean willingToShareSurplus, BigDecimal minPricePerKwh) {
}
