package tn.esprit.energyshare.monitoring.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.dto.EnergyReadingRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;

import java.time.LocalDate;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class EnergyReadingService {

    private final HouseholdAccess access;
    private final EnergyReadingRepository repository;
    private final EnergyBalanceService balances;
    private final HouseholdVerificationService householdVerificationService;

    // Constructor injection
    public EnergyReadingService(
            EnergyReadingRepository repository,
            EnergyBalanceService balances,
            HouseholdAccess access,
            HouseholdVerificationService householdVerificationService) {

        this.repository = repository;
        this.balances = balances;
        this.access = access;
        this.householdVerificationService = householdVerificationService;
    }

    // ==========================================
    // CREATE - Enregistrer une mesure énergétique
    // ==========================================

    @Transactional
    public EnergyReading create(EnergyReadingRequest request) {

        // 1. Vérifier les droits d'accès Keycloak
        access.check(request.householdId());

        // 2. Vérifier l'existence du foyer via OpenFeign
        householdVerificationService.verifyHouseholdExists(
                request.householdId()
        );

        // 3. Vérifier les doublons
        if (repository.existsByHouseholdIdAndReadingDate(
                request.householdId(),
                request.readingDate())) {

            throw new DuplicateReadingException(
                    "Une mesure existe déjà pour ce foyer à cette date."
            );
        }

        // 4. Construire la mesure énergétique
        EnergyReading reading = new EnergyReading(
                request.householdId(),
                request.readingDate(),
                request.productionKwh(),
                request.consumptionKwh()
        );

        // 5. Enregistrer la mesure
        EnergyReading saved = repository.save(reading);

        // 6. Actualiser les bilans énergétiques
        balances.refreshBalancesCovering(
                saved.getHouseholdId(),
                saved.getReadingDate()
        );

        return saved;
    }

    // ==========================================
    // READ ALL - Récupérer toutes les mesures
    // ==========================================

    public List<EnergyReading> getAll() {

        return access.isAdmin()
                ? repository.findAll()
                : repository.findByHouseholdIdOrderByReadingDateAsc(
                access.household()
        );
    }

    // ==========================================
    // READ BY ID - Récupérer une mesure par ID
    // ==========================================

    public EnergyReading getById(Long id) {

        EnergyReading reading = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Mesure énergétique introuvable avec l'id : " + id
                ));

        // Vérifier les droits d'accès Keycloak
        access.check(reading.getHouseholdId());

        return reading;
    }

    // ==========================================
    // UPDATE - Modifier une mesure énergétique
    // ==========================================

    @Transactional
    public EnergyReading update(
            Long id,
            EnergyReadingRequest request) {

        // 1. Récupérer la mesure et vérifier l'accès
        EnergyReading reading = getById(id);

        // 2. Vérifier les droits sur le foyer demandé
        access.check(request.householdId());

        // 3. Vérifier l'existence du foyer via OpenFeign
        householdVerificationService.verifyHouseholdExists(
                request.householdId()
        );

        // 4. Vérifier les doublons
        if (repository.existsByHouseholdIdAndReadingDateAndIdNot(
                request.householdId(),
                request.readingDate(),
                id)) {

            throw new DuplicateReadingException(
                    "Une autre mesure existe déjà pour ce foyer à cette date."
            );
        }

        // 5. Sauvegarder les anciennes informations
        String oldHousehold = reading.getHouseholdId();
        LocalDate oldDate = reading.getReadingDate();

        // 6. Modifier les informations
        reading.setHouseholdId(request.householdId());
        reading.setReadingDate(request.readingDate());
        reading.setProductionKwh(request.productionKwh());
        reading.setConsumptionKwh(request.consumptionKwh());

        // 7. Enregistrer les modifications
        EnergyReading saved = repository.save(reading);

        // 8. Actualiser les anciens bilans
        balances.refreshBalancesCovering(
                oldHousehold,
                oldDate
        );

        // 9. Actualiser les nouveaux bilans si nécessaire
        if (!oldHousehold.equals(saved.getHouseholdId())
                || !oldDate.equals(saved.getReadingDate())) {

            balances.refreshBalancesCovering(
                    saved.getHouseholdId(),
                    saved.getReadingDate()
            );
        }

        return saved;
    }

    // ==========================================
    // DELETE - Supprimer une mesure énergétique
    // ==========================================

    @Transactional
    public void delete(Long id) {

        // 1. Récupérer la mesure et vérifier l'accès
        EnergyReading reading = getById(id);

        // 2. Supprimer la mesure
        repository.delete(reading);

        // 3. Actualiser les bilans énergétiques
        balances.refreshBalancesCovering(
                reading.getHouseholdId(),
                reading.getReadingDate()
        );
    }

    // ==========================================
    // READ BY HOUSEHOLD AND PERIOD
    // ==========================================

    public List<EnergyReading> getByHouseholdAndPeriod(
            String householdId,
            LocalDate from,
            LocalDate to) {

        // 1. Vérifier les droits d'accès Keycloak
        access.check(householdId);

        // 2. Récupérer toutes les mesures sans période
        if (from == null && to == null) {

            return repository
                    .findByHouseholdIdOrderByReadingDateAsc(
                            householdId.trim()
                    );
        }

        // 3. Vérifier la validité de la période
        if (from == null || to == null || from.isAfter(to)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Période invalide."
            );
        }

        // 4. Récupérer les mesures de la période
        return repository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        householdId.trim(),
                        from,
                        to
                );
    }
}