package com.energyshare.household_service;

import com.energyshare.household_service.controller.HouseholdController;
import com.energyshare.household_service.service.HouseholdService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class CurrentHouseholdTests {
    private final HouseholdService service = mock(HouseholdService.class);
    private final HouseholdController controller = new HouseholdController(service);

    private Jwt token(Object id) {
        var builder = Jwt.withTokenValue("test").header("alg", "RS256").subject("user");
        if (id != null) builder.claim("household_id", id);
        return builder.build();
    }

    @Test void readsOnlyAssignedHousehold() {
        controller.mine(token("42"));
        controller.mine(token(42));
        verify(service, times(2)).findById(42L);
        verifyNoMoreInteractions(service);
    }

    @Test void rejectsMissingOrInvalidIds() {
        for (Object id : new Object[] { null, "x", 0, -1, "9999999999999999999999" }) {
            var error = assertThrows(ResponseStatusException.class, () -> controller.mine(token(id)));
            assertEquals(403, error.getStatusCode().value());
        }
        verifyNoInteractions(service);
    }
}
