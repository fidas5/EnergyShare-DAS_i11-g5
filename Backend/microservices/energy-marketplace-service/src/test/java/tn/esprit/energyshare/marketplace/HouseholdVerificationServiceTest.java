package tn.esprit.energyshare.marketplace;

import feign.FeignException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.energyshare.marketplace.client.HouseholdClient;
import tn.esprit.energyshare.marketplace.dto.HouseholdResponseDTO;
import tn.esprit.energyshare.marketplace.service.HouseholdVerificationService;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HouseholdVerificationServiceTest {
    private final HouseholdClient client = mock(HouseholdClient.class);
    private final HouseholdVerificationService service = new HouseholdVerificationService(client);
    private static final BigDecimal PRICE = new BigDecimal("0.25");

    @ParameterizedTest
    @ValueSource(strings = {"0", "01", "-1", "abc", "9223372036854775808"})
    void invalidIdDoesNotCallHousehold(String id) {
        assertThrows(IllegalArgumentException.class, () -> service.verifyBuyer(id, "Ariana"));
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "SUSPENDED"})
    void bothParticipantsMustBeActive(String status) {
        when(client.getHouseholdById(1L)).thenReturn(new HouseholdResponseDTO(1L, "Ariana", status, true, null));
        assertThrows(IllegalStateException.class, () -> service.verifySeller("1", "Ariana", PRICE));
        assertThrows(IllegalStateException.class, () -> service.verifyBuyer("1", "Ariana"));
    }

    @Test
    void onlySellersNeedConsent() {
        when(client.getHouseholdById(1L)).thenReturn(new HouseholdResponseDTO(1L, "Ariana", "ACTIVE", null, null));
        service.verifyBuyer("1", " ariana ");
        assertThrows(IllegalStateException.class, () -> service.verifySeller("1", "Ariana", PRICE));
        assertThrows(IllegalStateException.class, () -> service.verifyBuyer("1", "Tunis"));
    }

    @Test
    void rechecksCurrentMinimumAndConsent() {
        when(client.getHouseholdById(1L)).thenReturn(
                new HouseholdResponseDTO(1L, "Ariana", "ACTIVE", true, null),
                new HouseholdResponseDTO(1L, "Ariana", "ACTIVE", true, PRICE),
                new HouseholdResponseDTO(1L, "Ariana", "ACTIVE", true, BigDecimal.ONE),
                new HouseholdResponseDTO(1L, "Ariana", "ACTIVE", false, null));
        service.verifySeller("1", "Ariana", PRICE);
        service.verifySeller("1", "ARIANA", new BigDecimal("0.250"));
        assertThrows(IllegalStateException.class, () -> service.verifySeller("1", "Ariana", PRICE));
        assertThrows(IllegalStateException.class, () -> service.verifySeller("1", "Ariana", PRICE));
    }

    @Test
    void rejectsMissingOrInconsistentHousehold() {
        when(client.getHouseholdById(1L)).thenReturn(null,
                new HouseholdResponseDTO(2L, "Ariana", "ACTIVE", true, null),
                new HouseholdResponseDTO(1L, null, "ACTIVE", true, null));
        for (int i = 0; i < 3; i++) {
            assertFailure(502);
        }
    }

    @Test
    void translatesFeignErrors() {
        when(client.getHouseholdById(1L)).thenThrow(FeignException.NotFound.class)
                .thenThrow(FeignException.ServiceUnavailable.class)
                .thenThrow(FeignException.GatewayTimeout.class)
                .thenThrow(FeignException.InternalServerError.class);
        assertFailure(404);
        assertFailure(503);
        assertFailure(503);
        assertFailure(502);
    }

    private void assertFailure(int code) {
        var error = assertThrows(ResponseStatusException.class, () -> service.verifyBuyer("1", "Ariana"));
        assertEquals(code, error.getStatusCode().value());
    }
}
