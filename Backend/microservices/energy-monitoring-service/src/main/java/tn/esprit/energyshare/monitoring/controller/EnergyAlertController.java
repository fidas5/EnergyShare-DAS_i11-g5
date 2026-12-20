package tn.esprit.energyshare.monitoring.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.energyshare.monitoring.dto.EnergyAlertRequest;
import tn.esprit.energyshare.monitoring.dto.EnergyAlertStatusRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyAlert;
import tn.esprit.energyshare.monitoring.service.EnergyAlertService;


import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/energy")
public class EnergyAlertController {

    private final EnergyAlertService service;

    public EnergyAlertController(EnergyAlertService service) {
        this.service = service;
    }

    @PostMapping("/alerts")
    public ResponseEntity<EnergyAlert> create(
            @Valid @RequestBody EnergyAlertRequest request) {
        EnergyAlert alert = service.createAlert(request);
        return ResponseEntity.created(URI.create(
                "/api/energy/alerts/" + alert.getId())).body(alert);
    }

    @GetMapping("/alerts/{id}")
    public EnergyAlert get(@PathVariable Long id) {
        return service.getAlert(id);
    }

    @PutMapping("/alerts/{id}")
    public EnergyAlert update(@PathVariable Long id,
                              @Valid @RequestBody EnergyAlertRequest request) {
        return service.updateAlert(id, request);
    }

    @PatchMapping("/alerts/{id}/status")
    public EnergyAlert updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody EnergyAlertStatusRequest request) {
        return service.updateAlertStatus(id, request.status());
    }

    @DeleteMapping("/alerts/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteAlert(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/households/{householdId}/alerts")
    public List<EnergyAlert> list(
            @PathVariable String householdId,
            @RequestParam(required = false) String status) {
        return service.listAlerts(householdId, status);
    }
}
