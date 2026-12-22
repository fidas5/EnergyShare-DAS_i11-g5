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
import java.util.Optional;
import java.util.List;


@Service
public class EnergyBalanceService {

    private final HouseholdAccess access;

    private final EnergyBalanceRepository balanceRepository;

    private final EnergyReadingRepository readingRepository;

    private final HouseholdVerificationService householdVerificationService;

    // Injection par constructeur
    public EnergyBalanceService(
            EnergyBalanceRepository balanceRepository,
            EnergyReadingRepository readingRepository,
            HouseholdAccess access,
            HouseholdVerificationService householdVerificationService) {

        this.access = access;
        this.balanceRepository = balanceRepository;
        this.readingRepository = readingRepository;
        this.householdVerificationService = householdVerificationService;
    }

    // ==========================================
    // CREATE - Créer un bilan énergétique
    // ==========================================

    @Transactional
    public EnergyBalance createBalance(EnergyBalanceRequest request) {

        // 1. Vérifier les droits d'accès
        access.check(request.householdId());

        // 2. Vérifier la période
        validatePeriod(
                request.periodStart(),
                request.periodEnd()
        );

        String householdId = request.householdId().trim();

        // 3. Vérifier les doublons
        if (balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId,
                        request.periodStart(),
                        request.periodEnd())
                .isPresent()) {

            throw conflict(
                    "A balance already exists for this household and period"
            );
        }

        // 4. Vérifier l'existence du foyer via OpenFeign
        householdVerificationService.verifyHouseholdExists(householdId);

        // 5. Calculer le bilan énergétique
        EnergyBalance balance = calculateBalance(
                householdId,
                request.periodStart(),
                request.periodEnd()
        );

        // 6. Enregistrer le bilan
        return balanceRepository.save(balance);
    }

    // READ : récupérer un bilan par son ID
    @Transactional(readOnly = true)
    public EnergyBalance getBalance(Long id) {
        EnergyBalance balance = balanceRepository.findById(id)
                .orElseThrow(() -> notFound(id));
        access.check(balance.getHouseholdId());
        return balance;
    }

    // READ : récupérer tous les bilans d'un foyer
    @Transactional(readOnly = true)
    public List<EnergyBalance> listBalances(String householdId) {
        access.check(householdId);
        return balanceRepository
                .findByHouseholdIdOrderByPeriodStartAsc(householdId.trim());
    }

    // READ : rechercher un bilan pour une période
    @Transactional(readOnly = true)
    public EnergyBalance getBalanceForPeriod(
            String householdId,
            LocalDate from,
            LocalDate to) {

        access.check(householdId);
        validatePeriod(from, to);

        return balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId.trim(), from, to)
                .orElseGet(() -> calculateBalance(householdId.trim(), from, to));
    }

    // ==========================================
    // UPDATE - Recalculer et modifier un bilan
    // ==========================================

    @Transactional
    public EnergyBalance updateBalance(
            Long id,
            EnergyBalanceRequest request) {

        // 1. Vérifier les droits d'accès au foyer demandé
        access.check(request.householdId());

        // 2. Vérifier la période
        validatePeriod(
                request.periodStart(),
                request.periodEnd()
        );

        // 3. Récupérer le bilan existant
        EnergyBalance balance = getBalance(id);

        String householdId = request.householdId().trim();

        // 4. Rechercher un éventuel doublon
        var existing = balanceRepository
                .findByHouseholdIdAndPeriodStartAndPeriodEnd(
                        householdId,
                        request.periodStart(),
                        request.periodEnd()
                );

        // 5. Vérifier qu'un autre bilan n'existe pas déjà
        if (existing.isPresent()) {

            Long existingId = existing.get().getId();

            if (existingId != null && !existingId.equals(id)) {

                throw conflict(
                        "A balance already exists for this household and period"
                );
            }
        }

        // 6. Vérifier l'existence du foyer via OpenFeign
        householdVerificationService.verifyHouseholdExists(householdId);

        // 7. Recalculer le bilan énergétique
        EnergyBalance calculated = calculateBalance(
                householdId,
                request.periodStart(),
                request.periodEnd()
        );

        // 8. Actualiser les données
        balance.setHouseholdId(calculated.getHouseholdId());
        balance.setPeriodStart(calculated.getPeriodStart());
        balance.setPeriodEnd(calculated.getPeriodEnd());

        balance.setTotalProductionKwh(
                calculated.getTotalProductionKwh()
        );

        balance.setTotalConsumptionKwh(
                calculated.getTotalConsumptionKwh()
        );

        balance.setSurplusKwh(calculated.getSurplusKwh());

        // 9. Enregistrer les modifications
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

        return compute(householdId, from, to).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Cannot create a balance without readings in the requested period"));
    }

    @Transactional(readOnly = true)
    public double declaredSurplus(String householdId, LocalDate from, LocalDate to) {
        access.check(householdId);
        return internalSurplus(householdId, from, to);
    }

    @Transactional(readOnly = true)
    public double internalSurplus(String householdId, LocalDate from, LocalDate to) {
        validatePeriod(from, to);
        return compute(householdId.trim(), from, to).map(EnergyBalance::getSurplusKwh).orElse(0.0);
    }

    private Optional<EnergyBalance> compute(String householdId, LocalDate from, LocalDate to) {
        List<EnergyReading> readings = readingRepository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(householdId, from, to);
        if (readings.isEmpty()) return Optional.empty();

        double production = readings.stream()
                .mapToDouble(EnergyReading::getProductionKwh)
                .sum();

        double consumption = readings.stream()
                .mapToDouble(EnergyReading::getConsumptionKwh)
                .sum();

        if (!Double.isFinite(production) || !Double.isFinite(consumption)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Energy total out of range");
        }
        double surplus = Math.max(production - consumption, 0.0);

        return Optional.of(new EnergyBalance(
                householdId,
                from,
                to,
                production,
                consumption,
                surplus));
    }

    // Appelée quand une EnergyReading change
    @Transactional
    public void refreshBalancesCovering(
            String householdId,
            LocalDate readingDate) {

        for (EnergyBalance balance : balanceRepository.findCoveringDate(householdId, readingDate)) {
            // The balances are managed by JPA in the same transaction as the changed reading.
            compute(householdId, balance.getPeriodStart(), balance.getPeriodEnd())
                    .ifPresentOrElse(updated -> {
                        balance.setTotalProductionKwh(updated.getTotalProductionKwh());
                        balance.setTotalConsumptionKwh(updated.getTotalConsumptionKwh());
                        balance.setSurplusKwh(updated.getSurplusKwh());
                    }, () -> balanceRepository.delete(balance));
        }
    }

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