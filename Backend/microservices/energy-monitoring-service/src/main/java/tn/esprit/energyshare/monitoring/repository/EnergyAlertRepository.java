package tn.esprit.energyshare.monitoring.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.energyshare.monitoring.entity.EnergyAlert;

import java.util.List;

public interface EnergyAlertRepository
        extends JpaRepository<EnergyAlert, Long> {

    List<EnergyAlert> findByHouseholdIdOrderByCreatedAtDesc(String householdId);

    List<EnergyAlert> findByHouseholdIdAndStatusOrderByCreatedAtDesc(
            String householdId, String status);
}
