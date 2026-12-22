package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.dto.EnergyAlertRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyAlert;
import tn.esprit.energyshare.monitoring.repository.EnergyAlertRepository;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnergyAlertServiceTest {

    // ==========================================
    // MOCKS
    // ==========================================

    @Mock
    private EnergyAlertRepository repository;

    @Mock
    private HouseholdAccess access;

    @Mock
    private HouseholdVerificationService householdVerificationService;

    @InjectMocks
    private EnergyAlertService service;

    // ==========================================
    // PREPARATION DES DONNEES
    // ==========================================

    private EnergyAlertRequest createRequest() {

        return new EnergyAlertRequest(
                "1",
                "ENERGY_SURPLUS",
                "Your household has an energy surplus.",
                "INFO",
                "UNREAD"
        );
    }

    private EnergyAlert createAlert() {

        return new EnergyAlert(
                "1",
                "ENERGY_SURPLUS",
                "Energy surplus detected.",
                "INFO",
                "UNREAD"
        );
    }

    // ==========================================
    // TEST 1 - Création réussie
    // ==========================================

    @Test
    void testCreateAlertSuccess() {

        EnergyAlertRequest request = createRequest();

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.createAlert(request);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());
        assertEquals("ENERGY_SURPLUS", result.getAlertType());
        assertEquals("INFO", result.getSeverity());
        assertEquals("UNREAD", result.getStatus());

        verify(access).check("1");

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository).save(any(EnergyAlert.class));
    }

    // ==========================================
    // TEST 2 - Statut par défaut UNREAD
    // ==========================================

    @Test
    void testCreateAlertDefaultStatus() {

        EnergyAlertRequest request = new EnergyAlertRequest(
                "1",
                "LOW_PRODUCTION",
                "Production is low.",
                "WARNING",
                null
        );

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.createAlert(request);

        assertEquals("UNREAD", result.getStatus());

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository).save(any(EnergyAlert.class));
    }

    // ==========================================
    // TEST 3 - Sévérité invalide
    // ==========================================

    @Test
    void testCreateAlertInvalidSeverity() {

        EnergyAlertRequest request = new EnergyAlertRequest(
                "1",
                "ENERGY_SURPLUS",
                "Test alert",
                "URGENT",
                "UNREAD"
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createAlert(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(householdVerificationService);

        verify(repository, never())
                .save(any(EnergyAlert.class));
    }

    // ==========================================
    // TEST 4 - Récupérer une alerte par ID
    // ==========================================

    @Test
    void testGetAlertSuccess() {

        EnergyAlert alert = createAlert();

        when(repository.findById(1L))
                .thenReturn(Optional.of(alert));

        EnergyAlert result = service.getAlert(1L);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());

        verify(access).check("1");
        verify(repository).findById(1L);

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 5 - Alerte introuvable
    // ==========================================

    @Test
    void testGetAlertNotFound() {

        when(repository.findById(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getAlert(99L)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verify(repository).findById(99L);

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 6 - Liste des alertes
    // ==========================================

    @Test
    void testListAlertsSuccess() {

        EnergyAlert alert1 = createAlert();

        EnergyAlert alert2 = new EnergyAlert(
                "1",
                "LOW_PRODUCTION",
                "Production is low.",
                "WARNING",
                "READ"
        );

        when(repository.findByHouseholdIdOrderByCreatedAtDesc("1"))
                .thenReturn(List.of(alert1, alert2));

        List<EnergyAlert> result =
                service.listAlerts("1", null);

        assertEquals(2, result.size());

        verify(access).check("1");

        verify(repository)
                .findByHouseholdIdOrderByCreatedAtDesc("1");

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 7 - Filtrer les alertes par statut
    // ==========================================

    @Test
    void testListAlertsByStatus() {

        EnergyAlert alert = createAlert();

        when(repository.findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                "1", "UNREAD"
        )).thenReturn(List.of(alert));

        List<EnergyAlert> result =
                service.listAlerts("1", "unread");

        assertEquals(1, result.size());
        assertEquals("UNREAD", result.get(0).getStatus());

        verify(repository)
                .findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                        "1", "UNREAD"
                );

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 8 - Modification réussie
    // ==========================================

    @Test
    void testUpdateAlertSuccess() {

        EnergyAlert existingAlert = createAlert();

        EnergyAlertRequest request = new EnergyAlertRequest(
                "1",
                "LOW_PRODUCTION",
                "New message",
                "WARNING",
                "READ"
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingAlert));

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.updateAlert(1L, request);

        assertEquals("LOW_PRODUCTION", result.getAlertType());
        assertEquals("New message", result.getMessage());
        assertEquals("WARNING", result.getSeverity());
        assertEquals("READ", result.getStatus());

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository).save(existingAlert);
    }

    // ==========================================
    // TEST 9 - Modifier uniquement le statut
    // ==========================================

    @Test
    void testUpdateAlertStatusSuccess() {

        EnergyAlert alert = createAlert();

        when(repository.findById(1L))
                .thenReturn(Optional.of(alert));

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result =
                service.updateAlertStatus(1L, "read");

        assertEquals("READ", result.getStatus());

        verify(repository).save(alert);

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 10 - Suppression réussie
    // ==========================================

    @Test
    void testDeleteAlertSuccess() {

        EnergyAlert alert = createAlert();

        when(repository.findById(1L))
                .thenReturn(Optional.of(alert));

        service.deleteAlert(1L);

        verify(access).check("1");

        verify(repository).delete(alert);

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 11 - Création avec foyer inexistant
    // ==========================================

    @Test
    void testCreateAlertWithNonExistingHousehold() {

        EnergyAlertRequest request = new EnergyAlertRequest(
                "999999",
                "ENERGY_SURPLUS",
                "Test alert",
                "INFO",
                "UNREAD"
        );

        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createAlert(request)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        verify(repository, never())
                .save(any(EnergyAlert.class));
    }

    // ==========================================
    // TEST 12 - Household indisponible
    // ==========================================

    @Test
    void testCreateAlertWhenHouseholdUnavailable() {

        EnergyAlertRequest request = createRequest();

        doThrow(new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Household Service unavailable"
        )).when(householdVerificationService)
                .verifyHouseholdExists("1");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createAlert(request)
        );

        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                exception.getStatusCode()
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository, never())
                .save(any(EnergyAlert.class));
    }

    // ==========================================
    // TEST 13 - Modification avec foyer inexistant
    // ==========================================

    @Test
    void testUpdateAlertWithNonExistingHousehold() {

        EnergyAlert existingAlert = createAlert();

        EnergyAlertRequest request = new EnergyAlertRequest(
                "999999",
                "LOW_PRODUCTION",
                "Updated message",
                "WARNING",
                "READ"
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingAlert));

        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateAlert(1L, request)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        verify(repository, never())
                .save(any(EnergyAlert.class));

        // Vérifier que les données initiales restent intactes
        assertEquals("1", existingAlert.getHouseholdId());
        assertEquals("INFO", existingAlert.getSeverity());
        assertEquals("UNREAD", existingAlert.getStatus());
    }

    // ==========================================
    // TEST 14 - Statut invalide
    // ==========================================

    @Test
    void testCreateAlertWithInvalidStatus() {

        EnergyAlertRequest request = new EnergyAlertRequest(
                "1",
                "ENERGY_SURPLUS",
                "Test alert",
                "INFO",
                "INVALID"
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createAlert(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(householdVerificationService);

        verify(repository, never())
                .save(any(EnergyAlert.class));
    }

    // ==========================================
    // TEST 15 - Conserver le statut existant
    // ==========================================

    @Test
    void testUpdateAlertWithoutStatusKeepsPreviousStatus() {

        EnergyAlert existingAlert = createAlert();

        existingAlert.setStatus("READ");

        EnergyAlertRequest request = new EnergyAlertRequest(
                "1",
                "LOW_PRODUCTION",
                "Updated alert",
                "WARNING",
                null
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingAlert));

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.updateAlert(1L, request);

        assertEquals("READ", result.getStatus());
        assertEquals("Updated alert", result.getMessage());

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository).save(existingAlert);
    }
}