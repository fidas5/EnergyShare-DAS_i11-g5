package tn.esprit.energyshare.monitoring.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import tn.esprit.energyshare.monitoring.dto.EnergyReadingRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.service.EnergyReadingService;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;

@RestController
public class EnergyReadingCrudController {

    private final EnergyReadingService service;

    public EnergyReadingCrudController(EnergyReadingService service) {
        this.service = service;
    }

    @GetMapping("/api/readings/health")
    public Map<String, String> health(@Value("${server.port}") String port) {
        return Map.of("service", "energy-monitoring-service", "instance", port,
                "message", "Monitoring accessible via API Gateway");
    }

    // CREATE READING
    @PostMapping({"/api/energy/readings", "/api/readings"})
    public ResponseEntity<EnergyReading> create(
            @Valid @RequestBody EnergyReadingRequest request) {

        EnergyReading reading = service.create(request);

        return ResponseEntity
                .created(URI.create("/api/energy/readings/" + reading.getId()))
                .body(reading);
    }

    // GET READING BY ID
    @GetMapping({"/api/energy/readings/{id}", "/api/readings/{id}"})
    public ResponseEntity<EnergyReading> get(@PathVariable Long id) {

        return ResponseEntity.ok(service.getById(id));
    }

    // UPDATE READING
    @PutMapping({"/api/energy/readings/{id}", "/api/readings/{id}"})
    public ResponseEntity<EnergyReading> update(
            @PathVariable Long id,
            @Valid @RequestBody EnergyReadingRequest request) {

        return ResponseEntity.ok(service.update(id, request));
    }

    // DELETE READING
    @DeleteMapping({"/api/energy/readings/{id}", "/api/readings/{id}"})
    public ResponseEntity<Void> delete(@PathVariable Long id) {

        service.delete(id);

        return ResponseEntity.noContent().build();
    }

    // GET ALL READINGS
    @GetMapping({"/api/energy/readings", "/api/readings"})
    public ResponseEntity<List<EnergyReading>> list() {

        return ResponseEntity.ok(service.getAll());
    }

    // GET READINGS BY HOUSEHOLD AND PERIOD
    @GetMapping("/api/energy/households/{householdId}/readings")
    public ResponseEntity<List<EnergyReading>> listByHousehold(
            @PathVariable String householdId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {

        return ResponseEntity.ok(
                service.getByHouseholdAndPeriod(householdId, from, to)
        );
    }
}
