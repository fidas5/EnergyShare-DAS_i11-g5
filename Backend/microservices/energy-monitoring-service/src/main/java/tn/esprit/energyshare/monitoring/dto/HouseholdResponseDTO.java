package tn.esprit.energyshare.monitoring.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HouseholdResponseDTO(
        Long id
) {}