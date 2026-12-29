package com.energyshare.household_service;

import com.energyshare.household_service.controller.HouseholdController;
import com.energyshare.household_service.controller.UserController;
import com.energyshare.household_service.entity.User;
import com.energyshare.household_service.entity.UserRole;
import com.energyshare.household_service.repository.UserRepository;
import com.energyshare.household_service.service.HouseholdService;
import com.energyshare.household_service.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminProfileTests {
    private final UserRepository repo = mock(UserRepository.class);
    private final HouseholdService homes = mock(HouseholdService.class);
    private final UserService service = new UserService(repo, homes);
    private final UserController users = new UserController(service);

    private Jwt token(String... roles) {
        return Jwt.withTokenValue("test").header("alg","RS256").subject("test")
                .claim("realm_access", Map.of("roles", List.of(roles))).claim("household_id","3").build();
    }

    @Test void adminHasNoHomeEvenWithStaleClaim() {
        User user = new User();
        Jwt jwt = token("USER","ADMIN");
        users.create(user, jwt);
        assertEquals(UserRole.ADMIN, user.getRole());
        assertNull(user.getHouseholdId());
        verify(repo).save(user);
        assertThrows(ResponseStatusException.class, () -> new HouseholdController(homes).mine(jwt));
        verifyNoInteractions(homes);
    }

    @Test void memberKeepsAssignedHome() {
        User member = new User();
        users.create(member, token("USER"));
        assertEquals(UserRole.MEMBER, member.getRole());
        assertEquals(3L, member.getHouseholdId());
        verify(homes).findById(3L);
    }

    @Test void formCannotGrantAdminAccess() {
        User forged = new User();
        forged.setRole(UserRole.ADMIN);
        assertThrows(ResponseStatusException.class, () -> users.create(forged, token("USER")));
        when(repo.findById(1L)).thenReturn(Optional.of(new User()));
        assertThrows(ResponseStatusException.class, () -> service.update(1L, forged));
        verify(repo, never()).save(any());
    }

    @Test void adminCannotBeReassignedThroughTheEditor() {
        User existing = new User();
        existing.setRole(UserRole.ADMIN);
        when(repo.findById(1L)).thenReturn(Optional.of(existing));
        User change = new User();
        change.setRole(UserRole.ADMIN);
        change.setHouseholdId(3L);
        assertThrows(ResponseStatusException.class, () -> service.update(1L, change));
        verifyNoInteractions(homes);
        verify(repo, never()).save(any());
    }
}
