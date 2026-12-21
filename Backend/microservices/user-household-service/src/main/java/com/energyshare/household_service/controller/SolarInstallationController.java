package com.energyshare.household_service.controller;

import com.energyshare.household_service.entity.SolarInstallation;
import com.energyshare.household_service.service.SolarInstallationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/solar-installations")
@RequiredArgsConstructor
public class SolarInstallationController {

    private final SolarInstallationService service;

    @GetMapping
    public List<SolarInstallation> all(@RequestParam(required = false) Long householdId) {
        return service.findAll(householdId);
    }

    @GetMapping("/{id}")
    public SolarInstallation one(@PathVariable Long id) {
        return service.findById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SolarInstallation create(@Valid @RequestBody SolarInstallation s) {
        return service.create(s);
    }

    @PutMapping("/{id}")
    public SolarInstallation update(@PathVariable Long id, @Valid @RequestBody SolarInstallation s) {
        return service.update(id, s);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}