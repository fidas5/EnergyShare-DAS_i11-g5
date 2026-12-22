package tn.esprit.energyshare.monitoring.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import tn.esprit.energyshare.monitoring.dto.HouseholdResponseDTO;

@FeignClient(name = "user-household-service")
public interface HouseholdClient {

    @GetMapping("/api/households/{id}")
    HouseholdResponseDTO getHouseholdById(
            @PathVariable("id") Long id
    );
}