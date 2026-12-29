package com.energyshare.household_service.service;

import com.energyshare.household_service.entity.User;
import com.energyshare.household_service.entity.UserRole;
import com.energyshare.household_service.exception.ResourceNotFoundException;
import com.energyshare.household_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository repo;
    private final HouseholdService householdService;

    public List<User> findAll() {
        return repo.findAll();
    }

    public User findById(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    public User create(User u) {
        u.setId(null);

        if (u.getKeycloakId() == null || u.getKeycloakId().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Keycloak ID is required"
            );
        }

        if (repo.findByKeycloakId(u.getKeycloakId()).isPresent()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A profile already exists for this Keycloak account"
            );
        }

        if (repo.existsByEmail(u.getEmail())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email already used"
            );
        }

        if (u.getHouseholdId() != null) {
            householdService.findById(u.getHouseholdId());
        }

        return repo.save(u);
    }

    public User update(Long id, User in) {
        User e = findById(id);
        if ((e.getRole() == UserRole.ADMIN) != (in.getRole() == UserRole.ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin access is managed by Keycloak");
        }
        if (e.getRole() == UserRole.ADMIN && in.getHouseholdId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An administrator cannot belong to a household");
        }
        if (in.getHouseholdId() != null) {
            householdService.findById(in.getHouseholdId());
        }
        e.setFirstName(in.getFirstName());
        e.setLastName(in.getLastName());
        e.setEmail(in.getEmail());
        e.setPhone(in.getPhone());
        e.setRole(in.getRole());
        e.setHouseholdId(in.getHouseholdId());
        return repo.save(e);
    }
    public User findByKeycloakId(String keycloakId) {
        return repo.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found for Keycloak ID: " + keycloakId
                ));
    }


    public void delete(Long id) {
        repo.delete(findById(id));
    }
}
