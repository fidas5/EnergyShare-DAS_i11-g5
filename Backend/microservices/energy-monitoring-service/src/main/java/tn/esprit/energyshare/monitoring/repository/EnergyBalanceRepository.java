package tn.esprit.energyshare.monitoring.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EnergyBalanceRepository
        extends JpaRepository<EnergyBalance, Long> {

    List<EnergyBalance> findByHouseholdIdOrderByPeriodStartAsc(
            String householdId);

    Optional<EnergyBalance> findByHouseholdIdAndPeriodStartAndPeriodEnd(
            String householdId, LocalDate periodStart, LocalDate periodEnd);

    @Query("""
            select b from EnergyBalance b
            where b.householdId = :householdId
              and b.periodStart <= :readingDate
              and b.periodEnd >= :readingDate
            """)
    List<EnergyBalance> findCoveringDate(
            @Param("householdId") String householdId,
            @Param("readingDate") LocalDate readingDate);
}
