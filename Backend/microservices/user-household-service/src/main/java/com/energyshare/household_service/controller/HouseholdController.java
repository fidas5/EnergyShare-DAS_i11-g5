package com.energyshare.household_service.controller;

import com.energyshare.household_service.entity.Household;
import com.energyshare.household_service.service.HouseholdService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/households")
@RequiredArgsConstructor
public class HouseholdController {

    private final HouseholdService service;

    @GetMapping("/me")
    public Household mine(@AuthenticationPrincipal Jwt jwt) {
        var access = jwt.getClaimAsMap("realm_access");
        if (access != null && access.get("roles") instanceof java.util.Collection<?> roles
                && roles.contains("ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Select a household from Administration");
        }
        Object claim = jwt.getClaim("household_id");
        try {
            long id = Long.parseLong(String.valueOf(claim).trim());
            if (id > 0) return service.findById(id);
        } catch (NumberFormatException ignored) {
            // Missing and invalid claims must never fall back to an arbitrary household.
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No valid household assigned");
    }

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
