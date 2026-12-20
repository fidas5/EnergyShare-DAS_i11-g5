package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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

    @InjectMocks
    private EnergyBalanceService service;

    private final LocalDate date = LocalDate.of(2026, 12, 18);

    private EnergyBalanceRequest createRequest() {
        return new EnergyBalanceRequest(
                "HOUSE-001",
                date,
                date
        );
    }

    private List<EnergyReading> createReadings() {
        return List.of(
                new EnergyReading(
                        "HOUSE-001", date, 15.5, 10.2
                ),
                new EnergyReading(
                        "HOUSE-001", date, 10.0, 5.0
                )
        );
    }

    private EnergyBalance createBalance() {
        return new EnergyBalance(
                "HOUSE-001",
                date,
                date,
                25.5,
                15.2,
                10.3
        );
    }

    // 1. CREATE : création réussie
    @Test
    void testCreateBalanceSuccess() {
        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "HOUSE-001", date, date
                )).thenReturn(createReadings());

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result = service.createBalance(request);

        assertNotNull(result);
        assertEquals("HOUSE-001", result.getHouseholdId());
        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);
        assertEquals(15.2, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(10.3, result.getSurplusKwh(), 0.001);

        verify(balanceRepository).save(any(EnergyBalance.class));
    }

    // 2. CREATE : bilan déjà existant
    @Test
    void testCreateBalanceAlreadyExists() {
        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.of(createBalance()));

        assertThrows(
                ResponseStatusException.class,
                () -> service.createBalance(request)
        );

        verify(balanceRepository, never()).save(any(EnergyBalance.class));
    }

    // 3. CREATE : aucune mesure disponible
    @Test
    void testCreateBalanceWithoutReadings() {
        EnergyBalanceRequest request = createRequest();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "HOUSE-001", date, date
                )).thenReturn(List.of());

        assertThrows(
                ResponseStatusException.class,
                () -> service.createBalance(request)
        );

        verify(balanceRepository, never()).save(any(EnergyBalance.class));
    }

    // 4. CREATE : période invalide
    @Test
    void testCreateBalanceInvalidPeriod() {
        EnergyBalanceRequest request = new EnergyBalanceRequest(
                "HOUSE-001",
                date.plusDays(1),
                date
        );

        assertThrows(
                ResponseStatusException.class,
                () -> service.createBalance(request)
        );

        verify(balanceRepository, never()).save(any(EnergyBalance.class));
    }

    // 5. READ : récupérer un bilan par ID
    @Test
    void testGetBalanceSuccess() {
        EnergyBalance balance = createBalance();

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(balance));

        EnergyBalance result = service.getBalance(1L);

        assertNotNull(result);
        assertEquals("HOUSE-001", result.getHouseholdId());

        verify(balanceRepository).findById(1L);
    }

    // 6. READ : bilan introuvable
    @Test
    void testGetBalanceNotFound() {
        when(balanceRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                ResponseStatusException.class,
                () -> service.getBalance(99L)
        );
    }

    // 7. READ : récupérer les bilans d'un foyer
    @Test
    void testListBalancesSuccess() {
        when(balanceRepository
                .findByHouseholdIdOrderByPeriodStartAsc("HOUSE-001"))
                .thenReturn(List.of(createBalance()));

        List<EnergyBalance> result =
                service.listBalances("HOUSE-001");

        assertEquals(1, result.size());
        assertEquals("HOUSE-001", result.get(0).getHouseholdId());

        verify(balanceRepository)
                .findByHouseholdIdOrderByPeriodStartAsc("HOUSE-001");
    }

    // 8. READ : rechercher un bilan pour une période
    @Test
    void testGetBalanceForPeriodSuccess() {
        EnergyBalance balance = createBalance();

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.of(balance));

        EnergyBalance result =
                service.getBalanceForPeriod("HOUSE-001", date, date);

        assertNotNull(result);
        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);

        verify(readingRepository, never())
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        any(), any(), any()
                );
    }

    // 9. READ : calculer un bilan sans l'enregistrer
    @Test
    void testGetBalanceForPeriodCalculateIfNotExists() {
        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "HOUSE-001", date, date
                )).thenReturn(createReadings());

        EnergyBalance result =
                service.getBalanceForPeriod("HOUSE-001", date, date);

        assertNotNull(result);
        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);
        assertEquals(15.2, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(10.3, result.getSurplusKwh(), 0.001);

        verify(balanceRepository, never()).save(any(EnergyBalance.class));
    }

    // 10. UPDATE : modifier un bilan
    @Test
    void testUpdateBalanceSuccess() {
        EnergyBalance existing = createBalance();
        EnergyBalanceRequest request = new EnergyBalanceRequest(
                "HOUSE-001", date, date
        );

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.of(existing));

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "HOUSE-001", date, date
                )).thenReturn(createReadings());

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result = service.updateBalance(1L, request);

        assertEquals(25.5, result.getTotalProductionKwh(), 0.001);
        assertEquals(15.2, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(10.3, result.getSurplusKwh(), 0.001);

        verify(balanceRepository).save(existing);
    }

    // 11. DELETE : supprimer un bilan
    @Test
    void testDeleteBalanceSuccess() {
        EnergyBalance balance = createBalance();

        when(balanceRepository.findById(1L))
                .thenReturn(Optional.of(balance));

        service.deleteBalance(1L);

        verify(balanceRepository).delete(balance);
    }

    // 12. LOGIQUE MÉTIER : surplus égal à zéro
    @Test
    void testCreateBalanceWithoutSurplus() {
        EnergyBalanceRequest request = createRequest();

        List<EnergyReading> readings = List.of(
                new EnergyReading(
                        "HOUSE-001", date, 5.0, 12.0
                )
        );

        when(balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "HOUSE-001", date, date
                )).thenReturn(Optional.empty());

        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "HOUSE-001", date, date
                )).thenReturn(readings);

        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyBalance result = service.createBalance(request);

        assertEquals(5.0, result.getTotalProductionKwh(), 0.001);
        assertEquals(12.0, result.getTotalConsumptionKwh(), 0.001);
        assertEquals(0.0, result.getSurplusKwh(), 0.001);
    }
}
