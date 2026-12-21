package com.energyshare.household_service.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "solar_installations")
@Getter
@Setter
@NoArgsConstructor
public class SolarInstallation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    private Long householdId;

    @NotNull
    @Positive
    private Double capacityKw;

    @Positive
    private Integer panelCount;

    private String inverterType;

    private LocalDate installationDate;

    private Boolean active = true;
}
