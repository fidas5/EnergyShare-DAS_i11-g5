package com.energyshare.household_service.service;

import com.energyshare.household_service.entity.SolarInstallation;
import com.energyshare.household_service.exception.ResourceNotFoundException;
import com.energyshare.household_service.repository.SolarInstallationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SolarInstallationService {

    private final SolarInstallationRepository repo;
    private final HouseholdService householdService;

    public List<SolarInstallation> findAll(Long householdId) {
        return householdId == null ? repo.findAll() : repo.findByHouseholdId(householdId);
    }

    public SolarInstallation findById(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SolarInstallation", id));
    }

    public SolarInstallation create(SolarInstallation s) {
        s.setId(null);
        householdService.findById(s.getHouseholdId());
        return repo.save(s);
    }

    public SolarInstallation update(Long id, SolarInstallation in) {
        SolarInstallation e = findById(id);
        householdService.findById(in.getHouseholdId());
        e.setHouseholdId(in.getHouseholdId());
        e.setCapacityKw(in.getCapacityKw());
        e.setPanelCount(in.getPanelCount());
        e.setInverterType(in.getInverterType());
        e.setInstallationDate(in.getInstallationDate());
        e.setActive(in.getActive());
        return repo.save(e);
    }

    public void delete(Long id) {
        repo.delete(findById(id));
    }
}
