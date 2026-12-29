package tn.esprit.energyshare.marketplace.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.energyshare.marketplace.dto.HouseholdResponseDTO;

@FeignClient(name = "user-household-service", configuration = HouseholdTokenRelay.class)
public interface HouseholdClient {
    @GetMapping("/api/internal/households/{id}")
    HouseholdResponseDTO getHouseholdById(@PathVariable("id") Long id);
}
