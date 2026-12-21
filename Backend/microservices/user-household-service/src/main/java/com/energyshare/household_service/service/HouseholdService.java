package com.energyshare.household_service.service;

import com.energyshare.household_service.entity.Household;
import com.energyshare.household_service.exception.ResourceNotFoundException;
import com.energyshare.household_service.repository.HouseholdRepository;
import com.energyshare.household_service.repository.SolarInstallationRepository;
import com.energyshare.household_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class HouseholdService {

    private final HouseholdRepository repo;
    private final UserRepository userRepo;
    private final SolarInstallationRepository solarRepo;

    public List<Household> findAll() {
        return repo.findAll();
    }

    public Household findById(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Household", id));
    }

    public Household create(Household h) {
        h.setId(null);
        return repo.save(h);
    }

    public Household update(Long id, Household in) {
        Household e = findById(id);
        e.setName(in.getName());
        e.setAddress(in.getAddress());
        e.setCity(in.getCity());
        e.setGovernorate(in.getGovernorate());
        e.setParticipationStatus(in.getParticipationStatus());
        e.setWillingToShareSurplus(in.getWillingToShareSurplus());
        e.setMinPricePerKwh(in.getMinPricePerKwh());
        return repo.save(e);
    }

    public void delete(Long id) {
        Household h = findById(id);
        if (userRepo.existsByHouseholdId(id) || solarRepo.existsByHouseholdId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Household still has users or solar installations");
        }
        repo.delete(h);
    }
}