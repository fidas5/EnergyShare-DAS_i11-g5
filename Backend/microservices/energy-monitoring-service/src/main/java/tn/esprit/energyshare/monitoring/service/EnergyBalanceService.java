package tn.esprit.energyshare.monitoring.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.dto.EnergyBalanceRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyBalance;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyBalanceRepository;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class EnergyBalanceService {

    private final EnergyBalanceRepository balanceRepository;
    private final EnergyReadingRepository readingRepository;

    public EnergyBalanceService(
            EnergyBalanceRepository balanceRepository,
            EnergyReadingRepository readingRepository) {
        this.balanceRepository = balanceRepository;
        this.readingRepository = readingRepository;
    }

    // CREATE
    @Transactional
    public EnergyBalance createBalance(EnergyBalanceRequest request) {

        validatePeriod(request.periodStart(), request.periodEnd());

        String householdId = request.householdId().trim();

        if (balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId,
                        request.periodStart(),
                        request.periodEnd())
                .isPresent()) {

            throw conflict(
                    "A balance already exists for this household and period");
        }

        EnergyBalance balance = calculateBalance(
                householdId,
                request.periodStart(),
                request.periodEnd());

        return balanceRepository.save(balance);
    }

    // READ : récupérer un bilan par son ID
    @Transactional(readOnly = true)
    public EnergyBalance getBalance(Long id) {
        return balanceRepository.findById(id)
                .orElseThrow(() -> notFound(id));
    }

    // READ : récupérer tous les bilans d'un foyer
    @Transactional(readOnly = true)
    public List<EnergyBalance> listBalances(String householdId) {
        return balanceRepository
                .findByHouseholdIdOrderByPeriodStartAsc(householdId);
    }

    // READ : rechercher un bilan pour une période
    @Transactional(readOnly = true)
    public EnergyBalance getBalanceForPeriod(
            String householdId,
            LocalDate from,
            LocalDate to) {

        validatePeriod(from, to);

        return balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId, from, to)
                .orElseGet(() -> calculateBalance(householdId, from, to));
    }

    // UPDATE : recalculer et modifier un bilan existant
    @Transactional
    public EnergyBalance updateBalance(
            Long id,
            EnergyBalanceRequest request) {

        validatePeriod(request.periodStart(), request.periodEnd());

        EnergyBalance balance = getBalance(id);
        String householdId = request.householdId().trim();

        var existing = balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId,
                        request.periodStart(),
                        request.periodEnd());

        // Vérifier qu'un autre bilan n'existe pas déjà
        if (existing.isPresent()) {

            Long existingId = existing.get().getId();

            if (existingId != null && !existingId.equals(id)) {
                throw conflict(
                        "A balance already exists for this household and period");
            }
        }

        EnergyBalance calculated = calculateBalance(
                householdId,
                request.periodStart(),
                request.periodEnd());

        balance.setHouseholdId(calculated.getHouseholdId());
        balance.setPeriodStart(calculated.getPeriodStart());
        balance.setPeriodEnd(calculated.getPeriodEnd());
        balance.setTotalProductionKwh(calculated.getTotalProductionKwh());
        balance.setTotalConsumptionKwh(calculated.getTotalConsumptionKwh());
        balance.setSurplusKwh(calculated.getSurplusKwh());

        return balanceRepository.save(balance);
    }

    // DELETE
    @Transactional
    public void deleteBalance(Long id) {
        balanceRepository.delete(getBalance(id));
    }

    // LOGIQUE METIER : calculer un bilan à partir des EnergyReading
    private EnergyBalance calculateBalance(
            String householdId,
            LocalDate from,
            LocalDate to) {

        List<EnergyReading> readings = readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        householdId, from, to);

        if (readings.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Cannot create a balance without readings in the requested period");
        }

        double production = readings.stream()
                .mapToDouble(EnergyReading::getProductionKwh)
                .sum();

        double consumption = readings.stream()
                .mapToDouble(EnergyReading::getConsumptionKwh)
                .sum();

        double surplus = Math.max(production - consumption, 0.0);

        return new EnergyBalance(
                householdId,
                from,
                to,
                production,
                consumption,
                surplus);
    }

    // Appelée quand une EnergyReading change
    @Transactional
    public void refreshBalancesCovering(
            String householdId,
            LocalDate readingDate) {

        List<EnergyBalance> balances =
                balanceRepository.findCoveringDate(householdId, readingDate);

        refreshBalances(balances);
    }

    // Recalculer les bilans concernés par une modification ou suppression
    @Transactional
    public void refreshBalances(List<EnergyBalance> balances) {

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
                            balance.getPeriodStart(),
                            balance.getPeriodEnd());

            if (readings.isEmpty()) {
                balanceRepository.delete(balance);
                continue;
            }

            double production = readings.stream()
                    .mapToDouble(EnergyReading::getProductionKwh)
                    .sum();

            double consumption = readings.stream()
                    .mapToDouble(EnergyReading::getConsumptionKwh)
                    .sum();

            balance.setTotalProductionKwh(production);
            balance.setTotalConsumptionKwh(consumption);
            balance.setSurplusKwh(
                    Math.max(production - consumption, 0.0));
        }
    }

    // VALIDATION : vérifier les dates
    private static void validatePeriod(LocalDate from, LocalDate to) {

        if (from == null || to == null || from.isAfter(to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "The period start must be on or before the period end");
        }
    }

    // ERREUR : bilan introuvable
    private static ResponseStatusException notFound(Long id) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Energy balance not found: " + id);
    }

    // ERREUR : bilan déjà existant
    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message);
    }
}
