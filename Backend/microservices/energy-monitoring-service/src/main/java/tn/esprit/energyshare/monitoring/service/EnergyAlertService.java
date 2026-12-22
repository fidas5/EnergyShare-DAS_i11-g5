package tn.esprit.energyshare.monitoring.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tn.esprit.energyshare.monitoring.dto.EnergyAlertRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyAlert;
import tn.esprit.energyshare.monitoring.repository.EnergyAlertRepository;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class EnergyAlertService {

    // ==========================================
    // CONSTANTES
    // ==========================================

    private static final Set<String> SEVERITIES =
            Set.of("INFO", "WARNING", "CRITICAL");

    private static final Set<String> ALERT_STATUSES =
            Set.of("UNREAD", "READ", "ARCHIVED");

    // ==========================================
    // DEPENDANCES
    // ==========================================

    private final HouseholdAccess access;
    private final EnergyAlertRepository repository;
    private final HouseholdVerificationService householdVerificationService;

    public EnergyAlertService(
            EnergyAlertRepository repository,
            HouseholdAccess access,
            HouseholdVerificationService householdVerificationService) {

        this.repository = repository;
        this.access = access;
        this.householdVerificationService = householdVerificationService;
    }

    // ==========================================
    // CREATE - Créer une alerte énergétique
    // ==========================================

    @Transactional
    public EnergyAlert createAlert(EnergyAlertRequest request) {

        // 1. Vérifier les droits d'accès
        access.check(request.householdId());

        String householdId = request.householdId().trim();

        // 2. Vérifier la sévérité
        String severity = normalizeAndValidate(
                request.severity(),
                SEVERITIES,
                "severity"
        );

        // 3. Vérifier le statut
        String status = request.status() == null
                || request.status().isBlank()
                ? "UNREAD"
                : normalizeAndValidate(
                request.status(),
                ALERT_STATUSES,
                "status"
        );

        // 4. Vérifier l'existence du foyer via OpenFeign
        householdVerificationService.verifyHouseholdExists(
                householdId
        );

        // 5. Construire l'alerte
        EnergyAlert alert = new EnergyAlert(
                householdId,
                request.alertType().trim(),
                request.message().trim(),
                severity,
                status
        );

        // 6. Enregistrer l'alerte
        return repository.save(alert);
    }

    // ==========================================
    // READ - Récupérer une alerte par son ID
    // ==========================================

    @Transactional(readOnly = true)
    public EnergyAlert getAlert(Long id) {

        EnergyAlert alert = repository.findById(id)
                .orElseThrow(() -> notFound(id));

        // Vérifier les droits d'accès
        access.check(alert.getHouseholdId());

        return alert;
    }

    // ==========================================
    // READ - Récupérer les alertes d'un foyer
    // ==========================================

    @Transactional(readOnly = true)
    public List<EnergyAlert> listAlerts(
            String householdId,
            String status) {

        // 1. Vérifier les droits d'accès
        access.check(householdId);

        // 2. Récupérer toutes les alertes
        if (status == null || status.isBlank()) {

            return repository
                    .findByHouseholdIdOrderByCreatedAtDesc(
                            householdId.trim()
                    );
        }

        // 3. Vérifier le statut demandé
        String normalizedStatus = normalizeAndValidate(
                status,
                ALERT_STATUSES,
                "status"
        );

        // 4. Filtrer les alertes par statut
        return repository
                .findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                        householdId.trim(),
                        normalizedStatus
                );
    }

    // ==========================================
    // UPDATE - Modifier une alerte
    // ==========================================

    @Transactional
    public EnergyAlert updateAlert(
            Long id,
            EnergyAlertRequest request) {

        // 1. Vérifier les droits sur le foyer demandé
        access.check(request.householdId());

        // 2. Récupérer l'alerte existante
        EnergyAlert alert = getAlert(id);

        String householdId = request.householdId().trim();

        // 3. Vérifier la sévérité
        String severity = normalizeAndValidate(
                request.severity(),
                SEVERITIES,
                "severity"
        );

        // 4. Vérifier le nouveau statut
        String status = alert.getStatus();

        if (request.status() != null
                && !request.status().isBlank()) {

            status = normalizeAndValidate(
                    request.status(),
                    ALERT_STATUSES,
                    "status"
            );
        }

        // 5. Vérifier l'existence du foyer via OpenFeign
        householdVerificationService.verifyHouseholdExists(
                householdId
        );

        // 6. Modifier les informations
        alert.setHouseholdId(householdId);
        alert.setAlertType(request.alertType().trim());
        alert.setMessage(request.message().trim());
        alert.setSeverity(severity);
        alert.setStatus(status);

        // 7. Enregistrer les modifications
        return repository.save(alert);
    }

    // ==========================================
    // PATCH - Modifier uniquement le statut
    // ==========================================

    @Transactional
    public EnergyAlert updateAlertStatus(
            Long id,
            String status) {

        // 1. Récupérer l'alerte et vérifier les droits
        EnergyAlert alert = getAlert(id);

        // 2. Vérifier et modifier le statut
        alert.setStatus(
                normalizeAndValidate(
                        status,
                        ALERT_STATUSES,
                        "status"
                )
        );

        // 3. Enregistrer le nouveau statut
        return repository.save(alert);
    }

    // ==========================================
    // DELETE - Supprimer une alerte
    // ==========================================

    @Transactional
    public void deleteAlert(Long id) {

        EnergyAlert alert = getAlert(id);

        repository.delete(alert);
    }

    // ==========================================
    // VALIDATION - Sévérité et statut
    // ==========================================

    private static String normalizeAndValidate(
            String value,
            Set<String> allowed,
            String field) {

        String normalized = value == null
                ? ""
                : value.trim().toUpperCase(Locale.ROOT);

        if (!allowed.contains(normalized)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid " + field + " value"
            );
        }

        return normalized;
    }

    // ==========================================
    // EXCEPTION - Alerte introuvable
    // ==========================================

    private static ResponseStatusException notFound(Long id) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Energy alert not found: " + id
        );
    }
}