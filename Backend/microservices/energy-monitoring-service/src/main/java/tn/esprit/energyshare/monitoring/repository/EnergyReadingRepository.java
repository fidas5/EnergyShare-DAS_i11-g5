package tn.esprit.energyshare.monitoring.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;

import java.time.LocalDate;
import java.util.List;

public interface EnergyReadingRepository
        extends JpaRepository<EnergyReading, Long> {

    List<EnergyReading> findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
            String householdId, LocalDate from, LocalDate to);

    List<EnergyReading> findByHouseholdIdOrderByReadingDateAsc(String householdId);

    boolean existsByHouseholdIdAndReadingDate(String householdId, LocalDate readingDate);

    boolean existsByHouseholdIdAndReadingDateAndIdNot(
            String householdId, LocalDate readingDate, Long id);
}
