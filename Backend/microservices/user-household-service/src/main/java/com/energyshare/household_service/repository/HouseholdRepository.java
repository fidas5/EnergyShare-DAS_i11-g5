package com.energyshare.household_service.repository;

import com.energyshare.household_service.entity.Household;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdRepository extends JpaRepository<Household, Long> {
}