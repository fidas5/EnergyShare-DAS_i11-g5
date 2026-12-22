package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.dto.EnergyReadingRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnergyReadingServiceTest {

    @Mock
    private EnergyReadingRepository repository;

    @Mock
    private EnergyBalanceService balances;

    @Mock
    private HouseholdAccess access;

    @Mock
    private HouseholdVerificationService householdVerificationService;

    @InjectMocks
    private EnergyReadingService service;

    // ==========================================
    // PREPARATION DES DONNEES DE TEST
    // ==========================================

    private EnergyReadingRequest createRequest() {

        return new EnergyReadingRequest(
                "1",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );
    }

    // ==========================================
    // TEST 1 - Créer une mesure énergétique
    // ==========================================

    @Test
    void testCreateSuccess() {

        EnergyReadingRequest request = createRequest();

        when(repository.existsByHouseholdIdAndReadingDate(
                "1",
                LocalDate.of(2026, 12, 18)
        )).thenReturn(false);

        when(repository.save(any(EnergyReading.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyReading result = service.create(request);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());
        assertEquals(15.5, result.getProductionKwh());
        assertEquals(10.2, result.getConsumptionKwh());

        // Vérifier les droits d'accès
        verify(access).check("1");

        // Vérifier l'existence du foyer
        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        // Vérifier l'enregistrement
        verify(repository).save(any(EnergyReading.class));

        // Vérifier l'actualisation des bilans
        verify(balances).refreshBalancesCovering(
                "1",
                LocalDate.of(2026, 12, 18)
        );
    }

    // ==========================================
    // TEST 2 - Empêcher une création en doublon
    // ==========================================

    @Test
    void testCreateDuplicate() {

        EnergyReadingRequest request = createRequest();

        when(repository.existsByHouseholdIdAndReadingDate(
                "1",
                LocalDate.of(2026, 12, 18)
        )).thenReturn(true);

        assertThrows(
                DuplicateReadingException.class,
                () -> service.create(request)
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository, never())
                .save(any(EnergyReading.class));

        verifyNoInteractions(balances);
    }

    // ==========================================
    // TEST 3 - Récupérer toutes les mesures
    // ==========================================

    @Test
    void testGetAll() {

        EnergyReading reading1 = new EnergyReading(
                "1",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        EnergyReading reading2 = new EnergyReading(
                "2",
                LocalDate.of(2026, 12, 18),
                19.5,
                14.2
        );

        when(access.isAdmin()).thenReturn(true);

        when(repository.findAll())
                .thenReturn(List.of(reading1, reading2));

        List<EnergyReading> result = service.getAll();

        assertEquals(2, result.size());
        assertEquals("1", result.get(0).getHouseholdId());
        assertEquals("2", result.get(1).getHouseholdId());

        verify(access).isAdmin();

        verify(repository).findAll();
    }

    // ==========================================
    // TEST 4 - Récupérer une mesure par son ID
    // ==========================================

    @Test
    void testGetByIdSuccess() {

        EnergyReading reading = new EnergyReading(
                "1",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(reading));

        EnergyReading result = service.getById(1L);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());
        assertEquals(15.5, result.getProductionKwh());
        assertEquals(10.2, result.getConsumptionKwh());

        verify(repository).findById(1L);

        verify(access).check("1");
    }

    // ==========================================
    // TEST 5 - Rechercher une mesure inexistante
    // ==========================================

    @Test
    void testGetByIdNotFound() {

        when(repository.findById(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.getById(99L)
                );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verify(repository).findById(99L);

        verifyNoInteractions(balances);
    }

    // ==========================================
    // TEST 6 - Modifier une mesure énergétique
    // ==========================================

    @Test
    void testUpdateSuccess() {

        EnergyReading existingReading = new EnergyReading(
                "1",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        EnergyReadingRequest request =
                new EnergyReadingRequest(
                        "1",
                        LocalDate.of(2026, 12, 18),
                        20.0,
                        12.0
                );

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingReading));

        when(repository.existsByHouseholdIdAndReadingDateAndIdNot(
                "1",
                LocalDate.of(2026, 12, 18),
                1L
        )).thenReturn(false);

        when(repository.save(any(EnergyReading.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyReading result = service.update(1L, request);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());
        assertEquals(20.0, result.getProductionKwh());
        assertEquals(12.0, result.getConsumptionKwh());

        // Vérifier l'existence du foyer
        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        // Vérifier l'enregistrement
        verify(repository).save(existingReading);

        // Vérifier l'actualisation du bilan
        verify(balances).refreshBalancesCovering(
                "1",
                LocalDate.of(2026, 12, 18)
        );
    }

    // ==========================================
    // TEST 7 - Empêcher une modification en doublon
    // ==========================================

    @Test
    void testUpdateDuplicate() {

        EnergyReading existingReading = new EnergyReading(
                "1",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        EnergyReadingRequest request = createRequest();

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingReading));

        when(repository.existsByHouseholdIdAndReadingDateAndIdNot(
                "1",
                LocalDate.of(2026, 12, 18),
                1L
        )).thenReturn(true);

        assertThrows(
                DuplicateReadingException.class,
                () -> service.update(1L, request)
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(repository, never())
                .save(any(EnergyReading.class));

        verifyNoInteractions(balances);
    }

    // ==========================================
    // TEST 8 - Supprimer une mesure énergétique
    // ==========================================

    @Test
    void testDeleteSuccess() {

        EnergyReading reading = new EnergyReading(
                "1",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(reading));

        service.delete(1L);

        verify(access).check("1");

        verify(repository).delete(reading);

        verify(balances).refreshBalancesCovering(
                "1",
                LocalDate.of(2026, 12, 18)
        );
    }

    // ==========================================
    // TEST 9 - Refuser un foyer inexistant
    // ==========================================

    @Test
    void testCreateWithNonExistingHousehold() {

        EnergyReadingRequest request =
                new EnergyReadingRequest(
                        "999999",
                        LocalDate.of(2026, 12, 18),
                        20.0,
                        8.0
                );

        // Simuler un foyer inexistant
        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        // Exécuter la création
        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.create(request)
                );

        // Vérifier le statut HTTP
        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        // Vérifier le message d'erreur
        assertEquals(
                "Household not found: 999999",
                exception.getReason()
        );

        // Vérifier les droits d'accès
        verify(access).check("999999");

        // Vérifier l'appel au service de vérification
        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        // Vérifier qu'aucune mesure n'est enregistrée
        verify(repository, never())
                .save(any(EnergyReading.class));

        // Vérifier qu'aucun bilan n'est actualisé
        verifyNoInteractions(balances);
    }
}