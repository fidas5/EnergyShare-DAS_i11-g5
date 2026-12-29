package com.energyshare.household_service.controller;

import com.energyshare.household_service.entity.User;
import com.energyshare.household_service.service.UserService;
import com.energyshare.household_service.entity.UserRole;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService service;

    @GetMapping
    public List<User> all() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public User one(@PathVariable Long id) {
        return service.findById(id);
    }
    @GetMapping("/me")
    public User currentUser(@AuthenticationPrincipal Jwt jwt) {
        return service.findByKeycloakId(jwt.getSubject());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public User create(
            @Valid @RequestBody User u,
            @AuthenticationPrincipal Jwt jwt) {

        // Self-registration only. Never accept a role or a household from the form.
        var access = jwt.getClaimAsMap("realm_access");
        boolean admin = access != null && access.get("roles") instanceof java.util.Collection<?> roles
                && roles.contains("ADMIN");
        Object claim = admin ? null : jwt.getClaim("household_id");
        Long householdId = null;
        if (claim != null) {
            try {
                householdId = Long.valueOf(claim.toString().trim());
                if (householdId <= 0) throw new NumberFormatException();
            } catch (NumberFormatException ex) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid household_id");
            }
        }
        if (u.getRole() != UserRole.MEMBER ||
                (u.getHouseholdId() != null && !u.getHouseholdId().equals(householdId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid profile permissions");
        }
        u.setRole(admin ? UserRole.ADMIN : UserRole.MEMBER);
        u.setHouseholdId(householdId);
        u.setKeycloakId(jwt.getSubject());
        u.setCreatedAt(null);
        return service.create(u);
    }

    @PutMapping("/{id}")
    public User update(@PathVariable Long id, @Valid @RequestBody User u) {
        return service.update(id, u);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
