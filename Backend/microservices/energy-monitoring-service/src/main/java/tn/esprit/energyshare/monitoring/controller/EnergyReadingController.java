
package tn.esprit.energyshare.monitoring.controller;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import tn.esprit.energyshare.monitoring.dto.EnergyReadingRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.service.EnergyReadingService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/readings")
public class EnergyReadingController {

    private final EnergyReadingService service;

    @Value("${server.port}")
    private String port;

    public EnergyReadingController(EnergyReadingService service) {
        this.service = service;
    }

    // CREATE : ajouter une mesure énergétique
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EnergyReading create(
            @Valid @RequestBody EnergyReadingRequest request) {
        return service.create(request);
    }

    // READ : récupérer toutes les mesures
    @GetMapping
    public List<EnergyReading> getAll() {
        return service.getAll();
    }

    // READ : récupérer une mesure par son ID
    @GetMapping("/{id}")
    public EnergyReading getById(@PathVariable Long id) {
        return service.getById(id);
    }

    // UPDATE : modifier une mesure
    @PutMapping("/{id}")
    public EnergyReading update(
            @PathVariable Long id,
            @Valid @RequestBody EnergyReadingRequest request) {
        return service.update(id, request);
    }

    // DELETE : supprimer une mesure
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    // HEALTH : vérifier que le microservice fonctionne
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of(
                "service", "energy-monitoring-service",
                "message", "Monitoring accessible via API Gateway",
                "instance", port
        );
    }
}
