package tn.esprit.energyshare.monitoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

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

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EnergyMonitoringCrudTest {

    private final EnergyReadingRepository readings =
            mock(EnergyReadingRepository.class);

    private final EnergyBalanceRepository balances =
            mock(EnergyBalanceRepository.class);

    private final EnergyAlertRepository alerts =
            mock(EnergyAlertRepository.class);

    private final LocalDate date = LocalDate.of(2026, 12, 18);

    private MockMvc mvc;

    @BeforeEach
    void setUp() {

        EnergyReadingService readingService =
                new EnergyReadingService(readings);

        EnergyBalanceService balanceService =
                new EnergyBalanceService(balances, readings);

        EnergyAlertService alertService =
                new EnergyAlertService(alerts);

        mvc = MockMvcBuilders.standaloneSetup(
                        new EnergyReadingCrudController(readingService),
                        new EnergyBalanceController(balanceService),
                        new EnergyAlertController(alertService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    // =========================
    // ENERGY READING TESTS
    // =========================

    @Test
    void readingCrudUsesTheApiAndRejectsDuplicateHouseholdDates()
            throws Exception {

        EnergyReading reading = withId(
                new EnergyReading("hh-test", date, 20.0, 12.0),
                1L
        );

        when(readings.existsByHouseholdIdAndReadingDate(
                "hh-test", date))
                .thenReturn(false, true);

        when(readings.existsByHouseholdIdAndReadingDateAndIdNot(
                "hh-test", date, 1L))
                .thenReturn(false);

        when(readings.save(any(EnergyReading.class)))
                .thenAnswer(invocation -> {
                    EnergyReading reading1 = invocation.getArgument(0);
                    ReflectionTestUtils.setField(reading, "id", 1L);
                    return reading;
                });

        when(readings.findById(1L))
                .thenReturn(Optional.of(reading));

        when(readings.findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                "hh-test", date, date))
                .thenReturn(List.of(reading));

        // CREATE
        mvc.perform(post("/api/energy/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(readingBody(20, 12)))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Location", "/api/energy/readings/1"))
                .andExpect(jsonPath("$.householdId").value("hh-test"));

        // GET BY ID
        mvc.perform(get("/api/energy/readings/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productionKwh").value(20.0));

        // GET BY HOUSEHOLD AND PERIOD
        mvc.perform(get(
                        "/api/energy/readings/household/hh-test")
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

    // =========================
    // ENERGY BALANCE TESTS
    // =========================

    @Test
    void balanceCrudCalculatesTotalsAndReturnsNotFoundForMissingBalance()
            throws Exception {

        EnergyReading reading =
                new EnergyReading("hh-test", date, 20.0, 12.0);

        when(readings.findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                "hh-test", date, date))
                .thenReturn(List.of(reading));

        EnergyBalance balance = withId(
                new EnergyBalance(
                        "hh-test", date, date,
                        20.0, 12.0, 8.0),
                2L
        );

        when(balances.findByHouseholdIdAndPeriodStartAndPeriodEnd(
                "hh-test", date, date))
                .thenReturn(Optional.empty());

        when(balances.save(any(EnergyBalance.class)))
                .thenAnswer(invocation -> {
                    EnergyBalance saved = invocation.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 2L);
                    return saved;
                });

        when(balances.findById(2L))
                .thenReturn(Optional.of(balance));

        when(balances.findByHouseholdIdOrderByPeriodStartAsc("hh-test"))
                .thenReturn(List.of(balance));

        // CREATE BALANCE
        mvc.perform(post("/api/energy/balances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Location", "/api/energy/balances/2"))
                .andExpect(jsonPath("$.totalProductionKwh").value(20.0))
                .andExpect(jsonPath("$.surplusKwh").value(8.0));

        // GET BALANCE BY ID
        mvc.perform(get("/api/energy/balances/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2));

        // GET BALANCES BY HOUSEHOLD
        mvc.perform(get("/api/energy/households/hh-test/balances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(2));

        // UPDATE BALANCE
        mvc.perform(put("/api/energy/balances/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(balanceBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.surplusKwh").value(8.0));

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

    // =========================
    // ENERGY ALERT TESTS
    // =========================

    @Test
    void alertCrudSupportsStatusUpdatesAndFiltering()
            throws Exception {

        EnergyAlert alert = withId(
                new EnergyAlert(
                        "hh-test",
                        "HIGH_CONSUMPTION",
                        "High use",
                        "WARNING",
                        "UNREAD"),
                3L
        );

        when(alerts.save(any(EnergyAlert.class)))
                .thenAnswer(invocation -> {
                    EnergyAlert alert1 = invocation.getArgument(0);
                    ReflectionTestUtils.setField(alert, "id", 3L);
                    return alert;
                });

        when(alerts.findById(3L))
                .thenReturn(Optional.of(alert));

        when(alerts.findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                "hh-test", "UNREAD"))
                .thenReturn(List.of(alert));

        String alertBody = """
                {
                  "householdId": "hh-test",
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
        mvc.perform(get("/api/energy/households/hh-test/alerts")
                        .param("status", "UNREAD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3));

        // UPDATE ALERT
        mvc.perform(put("/api/energy/alerts/3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "householdId": "hh-test",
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

    // =========================
    // JSON REQUEST BODIES
    // =========================

    private String readingBody(double production, double consumption) {
        return """
                {
                  "householdId": "hh-test",
                  "readingDate": "%s",
                  "productionKwh": %s,
                  "consumptionKwh": %s
                }
                """.formatted(date, production, consumption);
    }

    private String balanceBody() {
        return """
                {
                  "householdId": "hh-test",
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
