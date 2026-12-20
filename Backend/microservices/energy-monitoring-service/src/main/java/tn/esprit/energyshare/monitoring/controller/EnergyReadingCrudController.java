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

@RestController
@RequestMapping("/api/energy")
public class EnergyReadingCrudController {

    private final EnergyReadingService service;

    public EnergyReadingCrudController(EnergyReadingService service) {
        this.service = service;
    }

    // CREATE READING
    @PostMapping("/readings")
    public ResponseEntity<EnergyReading> create(
            @Valid @RequestBody EnergyReadingRequest request) {

        EnergyReading reading = service.create(request);

        return ResponseEntity
                .created(URI.create("/api/energy/readings/" + reading.getId()))
                .body(reading);
    }

    // GET READING BY ID
    @GetMapping("/readings/{id}")
    public ResponseEntity<EnergyReading> get(@PathVariable Long id) {

        return ResponseEntity.ok(service.getById(id));
    }

    // UPDATE READING
    @PutMapping("/readings/{id}")
    public ResponseEntity<EnergyReading> update(
            @PathVariable Long id,
            @Valid @RequestBody EnergyReadingRequest request) {

        return ResponseEntity.ok(service.update(id, request));
    }

    // DELETE READING
    @DeleteMapping("/readings/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {

        service.delete(id);

        return ResponseEntity.noContent().build();
    }

    // GET ALL READINGS
    @GetMapping("/readings")
    public ResponseEntity<List<EnergyReading>> list() {

        return ResponseEntity.ok(service.getAll());
    }

    // GET READINGS BY HOUSEHOLD AND PERIOD
    @GetMapping("/households/{householdId}/readings")
    public ResponseEntity<List<EnergyReading>> listByHousehold(
            @PathVariable String householdId,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to) {

        return ResponseEntity.ok(
                service.getByHouseholdAndPeriod(householdId, from, to)
        );
    }
}