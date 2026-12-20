package tn.esprit.energyshare.monitoring.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.energyshare.monitoring.dto.EnergyAlertRequest;
import tn.esprit.energyshare.monitoring.dto.EnergyBalanceRequest;
import tn.esprit.energyshare.monitoring.dto.EnergyReadingRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyAlert;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyAlertRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyBalanceRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class EnergyMonitoringCrudService {

    private static final Set<String> SEVERITIES =
            Set.of("INFO", "WARNING", "CRITICAL");
    private static final Set<String> ALERT_STATUSES =
            Set.of("UNREAD", "READ", "ARCHIVED");

    private final EnergyReadingRepository readingRepository;
    private final EnergyBalanceRepository balanceRepository;
    private final EnergyAlertRepository alertRepository;

    public EnergyMonitoringCrudService(
            EnergyReadingRepository readingRepository,
            EnergyBalanceRepository balanceRepository,
            EnergyAlertRepository alertRepository) {
        this.readingRepository = readingRepository;
        this.balanceRepository = balanceRepository;
        this.alertRepository = alertRepository;
    }

    @Transactional
    public EnergyReading createReading(EnergyReadingRequest request) {
        validateEnergy(request.productionKwh(), request.consumptionKwh());
        if (readingRepository.existsByHouseholdIdAndReadingDate(
                request.householdId().trim(), request.readingDate())) {
            throw conflict("A reading already exists for this household and date");
        }

        EnergyReading reading = readingRepository.save(new EnergyReading(
                request.householdId().trim(), request.readingDate(),
                request.productionKwh(), request.consumptionKwh()));
        refreshBalancesCovering(reading.getHouseholdId(), reading.getReadingDate());
        return reading;
    }

    @Transactional(readOnly = true)
    public EnergyReading getReading(Long id) {
        return readingRepository.findById(id)
                .orElseThrow(() -> notFound("Energy reading", id));
    }

    @Transactional(readOnly = true)
    public List<EnergyReading> listReadings(
            String householdId, LocalDate from, LocalDate to) {
        if ((from == null) != (to == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Both from and to dates must be provided together");
        }
        if (from != null) {
            validatePeriod(from, to);
            return readingRepository
                    .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                            householdId, from, to);
        }
        return readingRepository.findByHouseholdIdOrderByReadingDateAsc(householdId);
    }

    @Transactional
    public EnergyReading updateReading(Long id, EnergyReadingRequest request) {
        validateEnergy(request.productionKwh(), request.consumptionKwh());
        EnergyReading reading = getReading(id);
        String oldHouseholdId = reading.getHouseholdId();
        LocalDate oldReadingDate = reading.getReadingDate();

        List<EnergyBalance> affectedBalances = new ArrayList<>(
                balanceRepository.findCoveringDate(oldHouseholdId, oldReadingDate));
        if (readingRepository.existsByHouseholdIdAndReadingDateAndIdNot(
                request.householdId(), request.readingDate(), id)) {
            throw conflict("A reading already exists for this household and date");
        }

        reading.setHouseholdId(request.householdId().trim());
        reading.setReadingDate(request.readingDate());
        reading.setProductionKwh(request.productionKwh());
        reading.setConsumptionKwh(request.consumptionKwh());
        readingRepository.save(reading);

        affectedBalances.addAll(balanceRepository.findCoveringDate(
                reading.getHouseholdId(), reading.getReadingDate()));
        refreshBalances(affectedBalances);
        return reading;
    }

    @Transactional
    public void deleteReading(Long id) {
        EnergyReading reading = getReading(id);
        List<EnergyBalance> affectedBalances = balanceRepository.findCoveringDate(
                reading.getHouseholdId(), reading.getReadingDate());
        readingRepository.delete(reading);
        refreshBalances(affectedBalances);
    }

    @Transactional
    public EnergyBalance createBalance(EnergyBalanceRequest request) {
        validatePeriod(request.periodStart(), request.periodEnd());
        return balanceRepository.save(calculateBalance(
                request.householdId().trim(),
                request.periodStart(), request.periodEnd()));
    }

    @Transactional(readOnly = true)
    public EnergyBalance getBalance(Long id) {
        return balanceRepository.findById(id)
                .orElseThrow(() -> notFound("Energy balance", id));
    }

    @Transactional(readOnly = true)
    public List<EnergyBalance> listBalances(String householdId) {
        return balanceRepository.findByHouseholdIdOrderByPeriodStartAsc(householdId);
    }

    @Transactional(readOnly = true)
    public EnergyBalance getBalanceForPeriod(
            String householdId, LocalDate from, LocalDate to) {
        validatePeriod(from, to);
        return balanceRepository.findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId, from, to)
                .orElseGet(() -> calculateBalance(householdId, from, to));
    }

    @Transactional
    public EnergyBalance updateBalance(Long id, EnergyBalanceRequest request) {
        validatePeriod(request.periodStart(), request.periodEnd());
        EnergyBalance balance = getBalance(id);
        EnergyBalance calculated = calculateBalance(
                request.householdId().trim(),
                request.periodStart(), request.periodEnd());

        balance.setHouseholdId(calculated.getHouseholdId());
        balance.setPeriodStart(calculated.getPeriodStart());
        balance.setPeriodEnd(calculated.getPeriodEnd());
        balance.setTotalProductionKwh(calculated.getTotalProductionKwh());
        balance.setTotalConsumptionKwh(calculated.getTotalConsumptionKwh());
        balance.setSurplusKwh(calculated.getSurplusKwh());
        return balanceRepository.save(balance);
    }

    @Transactional
    public void deleteBalance(Long id) {
        balanceRepository.delete(getBalance(id));
    }

    @Transactional
    public EnergyAlert createAlert(EnergyAlertRequest request) {
        String severity = normalizeAndValidate(
                request.severity(), SEVERITIES, "severity");
        String status = request.status() == null || request.status().isBlank()
                ? "UNREAD"
                : normalizeAndValidate(request.status(), ALERT_STATUSES, "status");
        return alertRepository.save(new EnergyAlert(
                request.householdId().trim(), request.alertType().trim(),
                request.message().trim(), severity, status));
    }

    @Transactional(readOnly = true)
    public EnergyAlert getAlert(Long id) {
        return alertRepository.findById(id)
                .orElseThrow(() -> notFound("Energy alert", id));
    }

    @Transactional(readOnly = true)
    public List<EnergyAlert> listAlerts(String householdId, String status) {
        if (status == null || status.isBlank()) {
            return alertRepository
                    .findByHouseholdIdOrderByCreatedAtDesc(householdId);
        }
        return alertRepository.findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                householdId, normalizeAndValidate(status, ALERT_STATUSES, "status"));
    }

    @Transactional
    public EnergyAlert updateAlert(Long id, EnergyAlertRequest request) {
        EnergyAlert alert = getAlert(id);
        alert.setHouseholdId(request.householdId().trim());
        alert.setAlertType(request.alertType().trim());
        alert.setMessage(request.message().trim());
        alert.setSeverity(normalizeAndValidate(
                request.severity(), SEVERITIES, "severity"));
        if (request.status() != null && !request.status().isBlank()) {
            alert.setStatus(normalizeAndValidate(
                    request.status(), ALERT_STATUSES, "status"));
        }
        return alertRepository.save(alert);
    }

    @Transactional
    public EnergyAlert updateAlertStatus(Long id, String status) {
        EnergyAlert alert = getAlert(id);
        alert.setStatus(normalizeAndValidate(status, ALERT_STATUSES, "status"));
        return alertRepository.save(alert);
    }

    @Transactional
    public void deleteAlert(Long id) {
        alertRepository.delete(getAlert(id));
    }

    private EnergyBalance calculateBalance(
            String householdId, LocalDate from, LocalDate to) {
        List<EnergyReading> readings = readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        householdId, from, to);
        if (readings.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cannot create a balance without readings in the requested period");
        }

        double production = readings.stream()
                .mapToDouble(EnergyReading::getProductionKwh).sum();
        double consumption = readings.stream()
                .mapToDouble(EnergyReading::getConsumptionKwh).sum();
        validateEnergy(production, consumption);
        double surplus = Math.max(production - consumption, 0.0);

        return new EnergyBalance(
                householdId, from, to, production, consumption, surplus);
    }

    private void refreshBalancesCovering(String householdId, LocalDate date) {
        refreshBalances(balanceRepository.findCoveringDate(householdId, date));
    }

    private void refreshBalances(List<EnergyBalance> balances) {
        Set<Long> uniqueIds = new LinkedHashSet<>();
        for (EnergyBalance balance : balances) {
            if (balance.getId() != null) {
                uniqueIds.add(balance.getId());
            }
        }
        for (Long balanceId : uniqueIds) {
            EnergyBalance balance = balanceRepository.findById(balanceId)
                    .orElse(null);
            if (balance == null) {
                continue;
            }
            List<EnergyReading> readings = readingRepository
                    .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                            balance.getHouseholdId(),
                            balance.getPeriodStart(), balance.getPeriodEnd());
            if (readings.isEmpty()) {
                balanceRepository.delete(balance);
                continue;
            }
            double production = readings.stream()
                    .mapToDouble(EnergyReading::getProductionKwh).sum();
            double consumption = readings.stream()
                    .mapToDouble(EnergyReading::getConsumptionKwh).sum();
            validateEnergy(production, consumption);
            balance.setTotalProductionKwh(production);
            balance.setTotalConsumptionKwh(consumption);
            balance.setSurplusKwh(Math.max(production - consumption, 0.0));
        }
    }

    private static void validateEnergy(Double production, Double consumption) {
        if (production == null || consumption == null
                || !Double.isFinite(production) || !Double.isFinite(consumption)
                || production < 0 || consumption < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Energy values must be finite and non-negative");
        }
    }

    private static void validatePeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The period start must be on or before the period end");
        }
    }

    private static String normalizeAndValidate(
            String value, Set<String> allowed, String field) {
        String normalized = value == null
                ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid " + field + " value");
        }
        return normalized;
    }

    private static ResponseStatusException notFound(String resource, Long id) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, resource + " not found: " + id);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
