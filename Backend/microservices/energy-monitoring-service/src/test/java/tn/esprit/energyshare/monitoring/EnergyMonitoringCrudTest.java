package tn.esprit.energyshare.monitoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.controller.ApiExceptionHandler;
import tn.esprit.energyshare.monitoring.controller.EnergyAlertController;
import tn.esprit.energyshare.monitoring.controller.EnergyBalanceController;
import tn.esprit.energyshare.monitoring.controller.EnergyReadingCrudController;

import tn.esprit.energyshare.monitoring.entity.EnergyAlert;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;

import tn.esprit.energyshare.monitoring.repository.EnergyAlertRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyBalanceRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import tn.esprit.energyshare.monitoring.service.EnergyReadingService;
import tn.esprit.energyshare.monitoring.service.EnergyBalanceService;
import tn.esprit.energyshare.monitoring.service.EnergyAlertService;
import tn.esprit.energyshare.monitoring.service.HouseholdAccess;
import tn.esprit.energyshare.monitoring.service.HouseholdVerificationService;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EnergyMonitoringCrudTest {

    // ==========================================
    // MOCKS
    // ==========================================

    private final EnergyReadingRepository readings =
            mock(EnergyReadingRepository.class);

    private final EnergyBalanceRepository balances =
            mock(EnergyBalanceRepository.class);

    private final EnergyAlertRepository alerts =
            mock(EnergyAlertRepository.class);

    private final HouseholdAccess access =
            mock(HouseholdAccess.class);

    private final HouseholdVerificationService householdVerificationService =
            mock(HouseholdVerificationService.class);

    private final LocalDate date =
            LocalDate.of(2026, 12, 18);

    private MockMvc mvc;

    // ==========================================
    // CONFIGURATION DES SERVICES ET CONTROLLERS
    // ==========================================

    @BeforeEach
    void setUp() {

        // Configuration du service des bilans
        EnergyBalanceService balanceService =
                new EnergyBalanceService(
                        balances,
                        readings,
                        access,
                        householdVerificationService
                );

        // Configuration du service des mesures
        EnergyReadingService readingService =
                new EnergyReadingService(
                        readings,
                        balanceService,
                        access,
                        householdVerificationService
                );

        // Configuration du service des alertes
        EnergyAlertService alertService =
                new EnergyAlertService(
                        alerts,
                        access,
                        householdVerificationService
                );

        // Configuration des contrôleurs
        mvc = MockMvcBuilders.standaloneSetup(
                        new EnergyReadingCrudController(readingService),
                        new EnergyBalanceController(balanceService),
                        new EnergyAlertController(alertService)
                )
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
    // ==========================================
    // TEST 1 - ENERGY READING CRUD
    // ==========================================

    @Test
    void readingCrudUsesTheApiAndRejectsDuplicateHouseholdDates()
            throws Exception {

        EnergyReading reading = withId(
                new EnergyReading("1", date, 20.0, 12.0),
                1L
        );

        when(readings.existsByHouseholdIdAndReadingDate(
                "1", date))
                .thenReturn(false, true);

        when(readings.existsByHouseholdIdAndReadingDateAndIdNot(
                "1", date, 1L))
                .thenReturn(false);

        when(readings.save(any(EnergyReading.class)))
                .thenAnswer(invocation -> {
                    EnergyReading saved = invocation.getArgument(0);
                    return withId(saved, 1L);
                });

        when(readings.findById(1L))
                .thenReturn(Optional.of(reading));

        when(readings
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(List.of(reading));

        // CREATE
        mvc.perform(post("/api/energy/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(readingBody(20, 12)))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Location", "/api/energy/readings/1"))
                .andExpect(jsonPath("$.householdId").value("1"))
                .andExpect(jsonPath("$.productionKwh").value(20.0))
                .andExpect(jsonPath("$.consumptionKwh").value(12.0));

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        // GET BY ID
        mvc.perform(get("/api/energy/readings/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productionKwh").value(20.0));

        // GET BY HOUSEHOLD AND PERIOD
        mvc.perform(get("/api/energy/households/1/readings")
                        .param("from", date.toString())
                        .param("to", date.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));

        // UPDATE
        mvc.perform(put("/api/energy/readings/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(readingBody(10, 15)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productionKwh").value(10.0))
                .andExpect(jsonPath("$.consumptionKwh").value(15.0));

        verify(householdVerificationService, times(2))
                .verifyHouseholdExists("1");

        // DUPLICATE READING
        mvc.perform(post("/api/energy/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(readingBody(20, 12)))
                .andExpect(status().isConflict());

        // DELETE
        mvc.perform(delete("/api/energy/readings/1"))
                .andExpect(status().isNoContent());

        verify(readings).delete(reading);
    }

    // ==========================================
    // TEST 2 - ENERGY BALANCE CRUD
    // ==========================================

    @Test
    void balanceCrudCalculatesTotalsAndReturnsNotFoundForMissingBalance()
            throws Exception {

        EnergyReading reading =
                new EnergyReading("1", date, 20.0, 12.0);

        when(readings
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(List.of(reading));

        EnergyBalance balance = withId(
                new EnergyBalance(
                        "1",
                        date,
                        date,
                        20.0,
                        12.0,
                        8.0
                ),
                2L
        );

        when(balances
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        when(balances.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> {
                    EnergyBalance saved = invocation.getArgument(0);
                    return withId(saved, 2L);
                });

        when(balances.findById(2L))
                .thenReturn(Optional.of(balance));

        when(balances.findByHouseholdIdOrderByPeriodStartAsc("1"))
                .thenReturn(List.of(balance));

        // CREATE BALANCE
        mvc.perform(post("/api/energy/balances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Location", "/api/energy/balances/2"))
                .andExpect(jsonPath("$.householdId").value("1"))
                .andExpect(jsonPath("$.totalProductionKwh").value(20.0))
                .andExpect(jsonPath("$.totalConsumptionKwh").value(12.0))
                .andExpect(jsonPath("$.surplusKwh").value(8.0));

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        // GET BALANCE BY ID
        mvc.perform(get("/api/energy/balances/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2));

        // GET BALANCES BY HOUSEHOLD
        mvc.perform(get("/api/energy/households/1/balances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(2));

        // UPDATE BALANCE
        mvc.perform(put("/api/energy/balances/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.surplusKwh").value(8.0));

        verify(householdVerificationService, times(2))
                .verifyHouseholdExists("1");

        // DELETE BALANCE
        mvc.perform(delete("/api/energy/balances/2"))
                .andExpect(status().isNoContent());

        verify(balances).delete(balance);

        // BALANCE NOT FOUND
        when(balances.findById(99L))
                .thenReturn(Optional.empty());

        mvc.perform(get("/api/energy/balances/99"))
                .andExpect(status().isNotFound());
    }

    // ==========================================
    // TEST 3 - ENERGY ALERT CRUD
    // ==========================================

    @Test
    void alertCrudSupportsStatusUpdatesAndFiltering()
            throws Exception {

        EnergyAlert alert = withId(
                new EnergyAlert(
                        "1",
                        "HIGH_CONSUMPTION",
                        "High use",
                        "WARNING",
                        "UNREAD"
                ),
                3L
        );

        when(alerts.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> {
                    EnergyAlert saved = invocation.getArgument(0);
                    return withId(saved, 3L);
                });

        when(alerts.findById(3L))
                .thenReturn(Optional.of(alert));

        when(alerts.findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                "1", "UNREAD"))
                .thenReturn(List.of(alert));

        String alertBody = """
                {
                  "householdId": "1",
                  "alertType": "HIGH_CONSUMPTION",
                  "message": "High use",
                  "severity": "WARNING"
                }
                """;

        // CREATE ALERT
        mvc.perform(post("/api/energy/alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alertBody))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Location", "/api/energy/alerts/3"))
                .andExpect(jsonPath("$.status").value("UNREAD"));

        // GET ALERT
        mvc.perform(get("/api/energy/alerts/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertType")
                        .value("HIGH_CONSUMPTION"));

        // FILTER ALERTS BY STATUS
        mvc.perform(get("/api/energy/households/1/alerts")
                        .param("status", "UNREAD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3));

        // UPDATE ALERT
        mvc.perform(put("/api/energy/alerts/3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "householdId": "1",
                                  "alertType": "HIGH_CONSUMPTION",
                                  "message": "Updated message",
                                  "severity": "CRITICAL",
                                  "status": "UNREAD"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message")
                        .value("Updated message"))
                .andExpect(jsonPath("$.severity")
                        .value("CRITICAL"));

        // UPDATE ALERT STATUS
        mvc.perform(patch("/api/energy/alerts/3/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READ"));

        // DELETE ALERT
        mvc.perform(delete("/api/energy/alerts/3"))
                .andExpect(status().isNoContent());

        verify(alerts).delete(alert);
    }

    // ==========================================
    // TEST 4 - READING AVEC FOYER INEXISTANT
    // ==========================================

    @Test
    void createReadingWithNonExistingHousehold()
            throws Exception {

        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        mvc.perform(post("/api/energy/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "householdId": "999999",
                                  "readingDate": "2026-12-18",
                                  "productionKwh": 20.0,
                                  "consumptionKwh": 8.0
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Household not found: 999999"));

        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        verify(readings, never())
                .save(any(EnergyReading.class));

        verify(balances, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 5 - BALANCE AVEC FOYER INEXISTANT
    // ==========================================

    @Test
    void createBalanceWithNonExistingHousehold()
            throws Exception {

        when(balances
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "999999", date, date
                )).thenReturn(Optional.empty());

        doThrow(new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Household not found: 999999"
        )).when(householdVerificationService)
                .verifyHouseholdExists("999999");

        mvc.perform(post("/api/energy/balances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "householdId": "999999",
                                  "periodStart": "2026-12-18",
                                  "periodEnd": "2026-12-18"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Household not found: 999999"));

        verify(householdVerificationService)
                .verifyHouseholdExists("999999");

        verifyNoInteractions(readings);

        verify(balances, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 6 - HOUSEHOLD SERVICE INDISPONIBLE
    // ==========================================

    @Test
    void createBalanceWhenHouseholdServiceUnavailable()
            throws Exception {

        when(balances
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        doThrow(new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Household Service unavailable"
        )).when(householdVerificationService)
                .verifyHouseholdExists("1");

        mvc.perform(post("/api/energy/balances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message")
                        .value("Household Service unavailable"));

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verifyNoInteractions(readings);

        verify(balances, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 7 - READING HOUSEHOLD INDISPONIBLE
    // ==========================================

    @Test
    void createReadingWhenHouseholdServiceUnavailable()
            throws Exception {

        doThrow(new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Household Service unavailable"
        )).when(householdVerificationService)
                .verifyHouseholdExists("1");

        mvc.perform(post("/api/energy/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(readingBody(20, 8)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message")
                        .value("Household Service unavailable"));

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(readings, never())
                .save(any(EnergyReading.class));

        verify(balances, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 8 - BILAN SANS MESURE ENERGETIQUE
    // ==========================================

    @Test
    void createBalanceWithoutReadings()
            throws Exception {

        when(balances
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.empty());

        when(readings
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        "1", date, date
                )).thenReturn(List.of());

        mvc.perform(post("/api/energy/balances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().is(422));

        verify(householdVerificationService)
                .verifyHouseholdExists("1");

        verify(balances, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // TEST 9 - BILAN DEJA EXISTANT
    // ==========================================

    @Test
    void createDuplicateBalance()
            throws Exception {

        EnergyBalance existing =
                withId(new EnergyBalance(
                        "1",
                        date,
                        date,
                        20.0,
                        12.0,
                        8.0
                ), 2L);

        when(balances
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        "1", date, date
                )).thenReturn(Optional.of(existing));

        mvc.perform(post("/api/energy/balances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().isConflict());

        verifyNoInteractions(householdVerificationService);
        verifyNoInteractions(readings);

        verify(balances, never())
                .save(any(EnergyBalance.class));
    }

    // ==========================================
    // JSON REQUEST BODIES
    // ==========================================

    private String readingBody(
            double production,
            double consumption) {

        return """
                {
                  "householdId": "1",
                  "readingDate": "%s",
                  "productionKwh": %s,
                  "consumptionKwh": %s
                }
                """.formatted(date, production, consumption);
    }

    private String balanceBody() {

        return """
                {
                  "householdId": "1",
                  "periodStart": "%s",
                  "periodEnd": "%s"
                }
                """.formatted(date, date);
    }

    private static <T> T withId(T entity, long id) {

        ReflectionTestUtils.setField(entity, "id", id);

        return entity;
    }
}
