package tn.esprit.energyshare.marketplace.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.energyshare.marketplace.entity.EnergyReservation;
import tn.esprit.energyshare.marketplace.service.EnergyReservationService;

// Simulates a trusted Transaction event only in a local demonstration.
@Profile("demo")
@RestController
public class ReservationDemoController {
    private final EnergyReservationService service;

    public ReservationDemoController(EnergyReservationService service) {
        this.service = service;
    }

    @PatchMapping("/api/reservations/{id}/confirm")
    public EnergyReservation confirm(@PathVariable String id) {
        return service.confirmReservation(id);
    }
}
