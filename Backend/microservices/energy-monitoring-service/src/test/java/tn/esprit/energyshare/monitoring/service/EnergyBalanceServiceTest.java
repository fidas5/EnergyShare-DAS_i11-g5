package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.dto.EnergyBalanceRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyBalanceRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnergyBalanceServiceTest {

    @Mock
    private EnergyBalanceRepository balanceRepository;

    @Mock
    private EnergyReadingRepository readingRepository;

    @Mock
    private HouseholdAccess access;

    @Mock
    private HouseholdVerificationService householdVerificationService;

    @InjectMocks
    private EnergyBalanceService service;

    private final LocalDate date = LocalDate.of(2026, 12, 18);

    // ==========================================
    // PREPARATION DES DONNEES
    // ==========================================

    private EnergyBalanceRequest createRequest() {
        return new EnergyBalanceRequest(
                "1",
                date,
                date
        );
    }

    private List<EnergyReading> createReadings() {
        return List.of(
                new EnergyReading(
                        "1", date, 25.5, 15.2
                )
        );
    }

    private EnergyBalance createBalance() {
        return new EnergyBalance(
                "1",
                date,
                date,
                25.5,
                15.2,
                10.3
        );
    }

    // ==========================================
    // TEST 1 - Création réussie
    // ==========================================

    @Test
    void testCreateBalanceSuccess() {

        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(createReadings());

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result = service.createBalance(request);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());
        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);
        assertEquals(15.2, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(10.3, result.getSurplusKwh(), 0.001);

        verify(access).check("1");

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(balanceRepository)
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 2 - Bilan déjà existant
    // ==========================================

    @Test
    void testCreateBalanceAlreadyExists() {

        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.of(createBalance()));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createBalance(request)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(balanceRepository, never())
                .save(any(EnergyBalance.class));

        verifyNoInteractions(householdVerificationService);
        verifyNoInteractions(readingRepository);
    }

    // ==========================================
    // TEST 3 - Aucune mesure disponible
    // ==========================================

    @Test
    void testCreateBalanceWithoutReadings() {

        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(List.of());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createBalance(request)
                );

        assertEquals(422, exception.getStatusCode().value());

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(balanceRepository, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 4 - Période invalide
    // ==========================================

    @Test
    void testCreateBalanceInvalidPeriod() {

        EnergyBalanceRequest request =
                new EnergyBalanceRequest(
                        "1",
                        date.plusDays(1),
                        date
                );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createBalance(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(householdVerificationService);
        verifyNoInteractions(balanceRepository);
        verifyNoInteractions(readingRepository);
    }

    // ==========================================
    // TEST 5 - Récupérer un bilan par ID
    // ==========================================

    @Test
    void testGetBalanceSuccess() {

        EnergyBalance balance = createBalance();

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(balance));

        EnergyBalance result = service.getBalance(1L);

        assertNotNull(result);
        assertEquals("1", result.getHouseholdId());

        verify(balanceRepository).findById(1L);
        verify(access).check("1");

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 6 - Bilan introuvable
    // ==========================================

    @Test
    void testGetBalanceNotFound() {

        when(balanceRepository.findById(99L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.getBalance(99L)
                );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verify(balanceRepository).findById(99L);

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 7 - Récupérer les bilans d'un foyer
    // ==========================================

    @Test
    void testListBalancesSuccess() {

        when(balanceRepository
                .findByHouseholdIdOrderByPeriodStartAsc("1"))
                .thenReturn(List.of(createBalance()));

        List<EnergyBalance> result =
                service.listBalances("1");

        assertEquals(1, result.size());
        assertEquals("1", result.get(0).getHouseholdId());

        verify(access).check("1");

        verify(balanceRepository)
                .findByHouseholdIdOrderByPeriodStartAsc("1");

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 8 - Rechercher un bilan par période
    // ==========================================

    @Test
    void testGetBalanceForPeriodSuccess() {

        EnergyBalance balance = createBalance();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.of(balance));

        EnergyBalance result =
                service.getBalanceForPeriod("1", date, date);

        assertNotNull(result);

        assertEquals(
                25.5,
                result.getTotalProductionKwh(),
                0.001
        );

        verifyNoInteractions(readingRepository);
        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 9 - Calculer un bilan sans sauvegarde
    // ==========================================

    @Test
    void testGetBalanceForPeriodCalculateIfNotExists() {

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(createReadings());

        EnergyBalance result =
                service.getBalanceForPeriod("1", date, date);

        assertNotNull(result);
        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);
        assertEquals(15.2, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(10.3, result.getSurplusKwh(), 0.001);

        verify(balanceRepository, never())
                .save(any(EnergyBalance.class));

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 10 - Modifier un bilan
    // ==========================================

    @Test
    void testUpdateBalanceSuccess() {

        EnergyBalance existing = createBalance();

        EnergyBalanceRequest request = createRequest();

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.of(existing));

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(List.of(
                new EnergyReading("1", date, 30.0, 12.0)
        ));

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result =
                service.updateBalance(1L, request);

        assertNotNull(result);
        assertEquals(30.0, result.getTotalProductionKwh(), 0.001);
        assertEquals(12.0, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(18.0, result.getSurplusKwh(), 0.001);

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(balanceRepository).save(existing);
    }

    // ==========================================
    // TEST 11 - Supprimer un bilan
    // ==========================================

    @Test
    void testDeleteBalanceSuccess() {

        EnergyBalance balance = createBalance();

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(balance));

        service.deleteBalance(1L);

        verify(access).check("1");

        verify(balanceRepository).delete(balance);

        verifyNoInteractions(householdVerificationService);
    }

    // ==========================================
    // TEST 12 - Surplus égal à zéro
    // ==========================================

    @Test
    void testCreateBalanceWithoutSurplus() {

        EnergyBalanceRequest request = createRequest();

        List<EnergyReading> readings = List.of(
                new EnergyReading(
                        "1", date, 5.0, 12.0
                )
        );

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(readings);

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result = service.createBalance(request);

        assertEquals(5.0, result.getTotalProductionKwh(), 0.001);
        assertEquals(12.0, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(0.0, result.getSurplusKwh(), 0.001);

        verify(householdVerificationService)
                .verifyHouseholdExists("1");
    }

    // ==========================================
    // TEST 13 - Création avec un foyer inexistant
    // ==========================================

    @Test
    void testCreateBalanceWithNonExistingHousehold() {

        EnergyBalanceRequest request =
                new EnergyBalanceRequest(
                        "999999",
                        date,
                        date
                );

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "999999", date, date
                )).thenReturn(Optional.empty());

        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createBalance(request)
                );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        assertEquals(
                "Household not found: 999999",
                exception.getReason()
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        verifyNoInteractions(readingRepository);

        verify(balanceRepository, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 14 - Modification avec foyer inexistant
    // ==========================================

    @Test
    void testUpdateBalanceWithNonExistingHousehold() {

        EnergyBalance existing = createBalance();

        EnergyBalanceRequest request =
                new EnergyBalanceRequest(
                        "999999",
                        date,
                        date
                );

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "999999", date, date
                )).thenReturn(Optional.empty());

        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.updateBalance(1L, request)
                );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        verifyNoInteractions(readingRepository);

        verify(balanceRepository, never())
                .save(any(EnergyBalance.class));

        // Le bilan initial doit rester inchangé
        assertEquals("1", existing.getHouseholdId());
    }

    // ==========================================
    // TEST 15 - Household Service indisponible
    // ==========================================

    @Test
    void testCreateBalanceWhenHouseholdServiceUnavailable() {

        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        doThrow(new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Household Service unavailable"
        )).when(householdVerificationService)
                .verifyHouseholdExists("1");

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createBalance(request)
                );

        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                exception.getStatusCode()
        );

        assertEquals(
                "Household Service unavailable",
                exception.getReason()
        );

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verifyNoInteractions(readingRepository);

        verify(balanceRepository, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 16 - Calcul sur plusieurs journées
    // ==========================================

    @Test
    void testCreateBalanceForMultipleDays() {

        LocalDate end = date.plusDays(1);

        EnergyBalanceRequest request =
                new EnergyBalanceRequest("1", date, end);

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, end
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, end
                )).thenReturn(List.of(
                new EnergyReading("1", date, 15.5, 10.2),
                new EnergyReading("1", end, 10.0, 5.0)
        ));

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result = service.createBalance(request);

        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);
        assertEquals(15.2, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(10.3, result.getSurplusKwh(), 0.001);

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(balanceRepository).save(result);
    }
}