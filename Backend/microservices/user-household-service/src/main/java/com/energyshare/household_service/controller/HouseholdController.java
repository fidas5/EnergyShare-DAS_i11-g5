package com.energyshare.household_service.controller;

import com.energyshare.household_service.entity.Household;
import com.energyshare.household_service.service.HouseholdService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/households")
@RequiredArgsConstructor
public class HouseholdController {

    private final HouseholdService service;

    @GetMapping
    public List<Household> all() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public Household one(@PathVariable Long id) {
        return service.findById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Household create(@Valid @RequestBody Household h) {
        return service.create(h);
    }

    @PutMapping("/{id}")
    public Household update(@PathVariable Long id, @Valid @RequestBody Household h) {
        return service.update(id, h);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}