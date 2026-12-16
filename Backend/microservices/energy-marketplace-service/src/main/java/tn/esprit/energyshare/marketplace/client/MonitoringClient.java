package tn.esprit.energyshare.marketplace.client;

import tn.esprit.energyshare.marketplace.dto.SurplusResponseDTO;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDateTime;

@FeignClient(name = "energy-monitoring-service")
public interface MonitoringClient {

    @GetMapping("/api/internal/energy/surplus")
    SurplusResponseDTO getSurplus(
            @RequestParam("householdId") String householdId,
            @RequestParam("startTime") LocalDateTime startTime,
            @RequestParam("endTime") LocalDateTime endTime
    );
}
