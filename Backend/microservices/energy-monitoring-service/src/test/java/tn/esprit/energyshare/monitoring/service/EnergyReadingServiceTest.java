package tn.esprit.energyshare.monitoring.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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

    @InjectMocks
    private EnergyReadingService service;

    private EnergyReadingRequest createRequest() {
        return new EnergyReadingRequest(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );
    }

    // TEST 1 : créer une mesure énergétique
    @Test
    void testCreateSuccess() {

        EnergyReadingRequest request = createRequest();

        when(repository.existsByHouseholdIdAndReadingDate(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18)
        )).thenReturn(false);

        when(repository.save(any(EnergyReading.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyReading result = service.create(request);

        assertNotNull(result);
        assertEquals("HOUSE-001", result.getHouseholdId());
        assertEquals(15.5, result.getProductionKwh());
        assertEquals(10.2, result.getConsumptionKwh());

        verify(repository).save(any(EnergyReading.class));
    }

    // TEST 2 : empêcher la création d'une mesure en doublon
    @Test
    void testCreateDuplicate() {

        EnergyReadingRequest request = createRequest();

        when(repository.existsByHouseholdIdAndReadingDate(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18)
        )).thenReturn(true);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.create(request)
        );

        verify(repository, never()).save(any(EnergyReading.class));
    }

    // TEST 3 : récupérer toutes les mesures
    @Test
    void testGetAll() {

        EnergyReading reading1 = new EnergyReading(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        EnergyReading reading2 = new EnergyReading(
                "HOUSE-002",
                LocalDate.of(2026, 12, 18),
                19.5,
                14.2
        );

        when(repository.findAll())
                .thenReturn(List.of(reading1, reading2));

        List<EnergyReading> result = service.getAll();

        assertEquals(2, result.size());
        assertEquals("HOUSE-001", result.get(0).getHouseholdId());
        assertEquals("HOUSE-002", result.get(1).getHouseholdId());

        verify(repository).findAll();
    }

    // TEST 4 : récupérer une mesure par son ID
    @Test
    void testGetByIdSuccess() {

        EnergyReading reading = new EnergyReading(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(reading));

        EnergyReading result = service.getById(1L);

        assertNotNull(result);
        assertEquals("HOUSE-001", result.getHouseholdId());

        verify(repository).findById(1L);
    }

    // TEST 5 : rechercher une mesure inexistante
    @Test
    void testGetByIdNotFound() {

        when(repository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.getById(99L)
        );

        verify(repository).findById(99L);
    }

    // TEST 6 : modifier une mesure énergétique
    @Test
    void testUpdateSuccess() {

        EnergyReading existingReading = new EnergyReading(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        EnergyReadingRequest request = new EnergyReadingRequest(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                20.0,
                12.0
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingReading));

        when(repository.existsByHouseholdIdAndReadingDateAndIdNot(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                1L
        )).thenReturn(false);

        when(repository.save(any(EnergyReading.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EnergyReading result = service.update(1L, request);

        assertEquals(20.0, result.getProductionKwh());
        assertEquals(12.0, result.getConsumptionKwh());

        verify(repository).save(existingReading);
    }

    // TEST 7 : empêcher la modification avec un doublon
    @Test
    void testUpdateDuplicate() {

        EnergyReading existingReading = new EnergyReading(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        EnergyReadingRequest request = createRequest();

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingReading));

        when(repository.existsByHouseholdIdAndReadingDateAndIdNot(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                1L
        )).thenReturn(true);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.update(1L, request)
        );

        verify(repository, never()).save(any(EnergyReading.class));
    }

    // TEST 8 : supprimer une mesure énergétique
    @Test
    void testDeleteSuccess() {

        EnergyReading reading = new EnergyReading(
                "HOUSE-001",
                LocalDate.of(2026, 12, 18),
                15.5,
                10.2
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(reading));

        service.delete(1L);

        verify(repository).delete(reading);
    }
}
