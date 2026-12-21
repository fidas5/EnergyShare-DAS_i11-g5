package com.energyshare.household_service.repository;

import com.energyshare.household_service.entity.SolarInstallation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SolarInstallationRepository extends JpaRepository<SolarInstallation, Long> {
    List<SolarInstallation> findByHouseholdId(Long householdId);
    boolean existsByHouseholdId(Long householdId);
}
