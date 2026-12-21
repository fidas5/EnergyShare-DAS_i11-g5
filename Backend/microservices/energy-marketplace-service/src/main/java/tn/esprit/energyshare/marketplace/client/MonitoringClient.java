package tn.esprit.energyshare.marketplace.client;

import tn.esprit.energyshare.marketplace.dto.SurplusResponseDTO;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDateTime;

@FeignClient(name = "energy-monitoring-service")
public interface MonitoringClient {

    @GetMapping("/api/internal/energy/surplus")
    SurplusResponseDTO getSurplus(
            @RequestParam("householdId") String householdId,
            @RequestParam("startTime") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
            @RequestParam("endTime") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime
    );
}
