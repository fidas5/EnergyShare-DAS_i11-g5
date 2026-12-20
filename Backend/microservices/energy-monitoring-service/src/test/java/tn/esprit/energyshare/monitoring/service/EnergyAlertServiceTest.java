package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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

    @Mock
    private EnergyAlertRepository repository;

    @InjectMocks
    private EnergyAlertService service;

    private EnergyAlertRequest createRequest() {
        return new EnergyAlertRequest(
                "HOUSE-001",
                "ENERGY_SURPLUS",
                "Your household has an energy surplus.",
                "INFO",
                "UNREAD"
        );
    }

    // 1. CREATE : création réussie
    @Test
    void testCreateAlertSuccess() {
        EnergyAlertRequest request = createRequest();

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.createAlert(request);

        assertNotNull(result);
        assertEquals("HOUSE-001", result.getHouseholdId());
        assertEquals("ENERGY_SURPLUS", result.getAlertType());
        assertEquals("INFO", result.getSeverity());
        assertEquals("UNREAD", result.getStatus());

        verify(repository).save(any(EnergyAlert.class));
    }

    // 2. CREATE : statut par défaut UNREAD
    @Test
    void testCreateAlertDefaultStatus() {
        EnergyAlertRequest request = new EnergyAlertRequest(
                "HOUSE-001",
                "LOW_PRODUCTION",
                "Production is low.",
                "WARNING",
                null
        );

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.createAlert(request);

        assertEquals("UNREAD", result.getStatus());
        verify(repository).save(any(EnergyAlert.class));
    }

    // 3. CREATE : sévérité invalide
    @Test
    void testCreateAlertInvalidSeverity() {
        EnergyAlertRequest request = new EnergyAlertRequest(
                "HOUSE-001",
                "ENERGY_SURPLUS",
                "Test alert",
                "URGENT",
                "UNREAD"
        );

        assertThrows(
                ResponseStatusException.class,
                () -> service.createAlert(request)
        );

        verify(repository, never()).save(any(EnergyAlert.class));
    }

    // 4. READ : récupérer une alerte par ID
    @Test
    void testGetAlertSuccess() {
        EnergyAlert alert = new EnergyAlert(
                "HOUSE-001",
                "ENERGY_SURPLUS",
                "Energy surplus detected.",
                "INFO",
                "UNREAD"
        );

        when(repository.findById(1L)).thenReturn(Optional.of(alert));

        EnergyAlert result = service.getAlert(1L);

        assertNotNull(result);
        assertEquals("HOUSE-001", result.getHouseholdId());

        verify(repository).findById(1L);
    }

    // 5. READ : alerte introuvable
    @Test
    void testGetAlertNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(
                ResponseStatusException.class,
                () -> service.getAlert(99L)
        );

        verify(repository).findById(99L);
    }

    // 6. READ : récupérer toutes les alertes d'un foyer
    @Test
    void testListAlertsSuccess() {
        EnergyAlert alert1 = new EnergyAlert(
                "HOUSE-001", "ENERGY_SURPLUS",
                "Surplus detected.", "INFO", "UNREAD"
        );

        EnergyAlert alert2 = new EnergyAlert(
                "HOUSE-001", "LOW_PRODUCTION",
                "Production is low.", "WARNING", "READ"
        );

        when(repository.findByHouseholdIdOrderByCreatedAtDesc("HOUSE-001"))
                .thenReturn(List.of(alert1, alert2));

        List<EnergyAlert> result = service.listAlerts("HOUSE-001", null);

        assertEquals(2, result.size());

        verify(repository)
                .findByHouseholdIdOrderByCreatedAtDesc("HOUSE-001");
    }

    // 7. READ : récupérer les alertes selon leur statut
    @Test
    void testListAlertsByStatus() {
        EnergyAlert alert = new EnergyAlert(
                "HOUSE-001", "ENERGY_SURPLUS",
                "Surplus detected.", "INFO", "UNREAD"
        );

        when(repository.findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                "HOUSE-001", "UNREAD"
        )).thenReturn(List.of(alert));

        List<EnergyAlert> result =
                service.listAlerts("HOUSE-001", "unread");

        assertEquals(1, result.size());
        assertEquals("UNREAD", result.get(0).getStatus());

        verify(repository)
                .findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                        "HOUSE-001", "UNREAD"
                );
    }

    // 8. UPDATE : modifier une alerte
    @Test
    void testUpdateAlertSuccess() {
        EnergyAlert existingAlert = new EnergyAlert(
                "HOUSE-001",
                "ENERGY_SURPLUS",
                "Old message",
                "INFO",
                "UNREAD"
        );

        EnergyAlertRequest request = new EnergyAlertRequest(
                "HOUSE-001",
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

        verify(repository).save(existingAlert);
    }

    // 9. UPDATE : modifier uniquement le statut
    @Test
    void testUpdateAlertStatusSuccess() {
        EnergyAlert alert = new EnergyAlert(
                "HOUSE-001",
                "ENERGY_SURPLUS",
                "Surplus detected.",
                "INFO",
                "UNREAD"
        );

        when(repository.findById(1L)).thenReturn(Optional.of(alert));

        when(repository.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyAlert result = service.updateAlertStatus(1L, "read");

        assertEquals("READ", result.getStatus());

        verify(repository).save(alert);
    }

    // 10. DELETE : supprimer une alerte
    @Test
    void testDeleteAlertSuccess() {
        EnergyAlert alert = new EnergyAlert(
                "HOUSE-001",
                "ENERGY_SURPLUS",
                "Surplus detected.",
                "INFO",
                "UNREAD"
        );

        when(repository.findById(1L)).thenReturn(Optional.of(alert));

        service.deleteAlert(1L);

        verify(repository).delete(alert);
    }
}
