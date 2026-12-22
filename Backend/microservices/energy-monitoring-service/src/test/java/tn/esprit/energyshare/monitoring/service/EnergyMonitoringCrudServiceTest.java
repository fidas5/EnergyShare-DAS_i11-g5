package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.energyshare.monitoring.dto.EnergyBalanceRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyBalanceRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EnergyMonitoringCrudServiceTest {

    private EnergyReadingRepository readingRepository;
    private EnergyBalanceRepository balanceRepository;
    private EnergyBalanceService service;

    @BeforeEach
    void setUp() {
        readingRepository = mock(EnergyReadingRepository.class);
        balanceRepository = mock(EnergyBalanceRepository.class);
        service = new EnergyBalanceService(
                balanceRepository, readingRepository,
                mock(HouseholdAccess.class), mock(HouseholdVerificationService.class));
        when(balanceRepository.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createBalanceCalculatesTotalsAndClampsNegativeSurplusToZero() {
        LocalDate from = LocalDate.of(2026, 11, 10);
        LocalDate to = LocalDate.of(2026, 11, 11);
        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", from, to))
                .thenReturn(List.of(
                        new EnergyReading("1", from, 20.0, 12.0),
                        new EnergyReading("1", to, 7.0, 20.0)));

        EnergyBalance balance = service.createBalance(
                new EnergyBalanceRequest("1", from, to));

        assertEquals(27.0, balance.getTotalProductionKwh());
        assertEquals(32.0, balance.getTotalConsumptionKwh());
        assertEquals(0.0, balance.getSurplusKwh());
        verify(balanceRepository).save(any(EnergyBalance.class));
    }

    @Test
    void createBalanceDoesNotInventZeroValuesWhenThereAreNoReadings() {
        LocalDate date = LocalDate.of(2026, 11, 10);
        when(readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date))
                .thenReturn(List.of());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createBalance(
                        new EnergyBalanceRequest("1", date, date)));

        assertEquals(422, exception.getStatusCode().value());
    }
}
