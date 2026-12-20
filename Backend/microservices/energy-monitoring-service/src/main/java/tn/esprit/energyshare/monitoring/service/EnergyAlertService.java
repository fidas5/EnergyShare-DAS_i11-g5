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

    private static final Set<String> SEVERITIES =
            Set.of("INFO", "WARNING", "CRITICAL");

    private static final Set<String> ALERT_STATUSES =
            Set.of("UNREAD", "READ", "ARCHIVED");

    private final EnergyAlertRepository repository;

    public EnergyAlertService(EnergyAlertRepository repository) {
        this.repository = repository;
    }

    // CREATE : créer une alerte
    @Transactional
    public EnergyAlert createAlert(EnergyAlertRequest request) {

        String severity = normalizeAndValidate(
                request.severity(), SEVERITIES, "severity");

        String status = request.status() == null
                || request.status().isBlank()
                ? "UNREAD"
                : normalizeAndValidate(
                request.status(), ALERT_STATUSES, "status");

        EnergyAlert alert = new EnergyAlert(
                request.householdId().trim(),
                request.alertType().trim(),
                request.message().trim(),
                severity,
                status);

        return repository.save(alert);
    }

    // READ : récupérer une alerte par son ID
    @Transactional(readOnly = true)
    public EnergyAlert getAlert(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> notFound(id));
    }

    // READ : récupérer les alertes d'un foyer
    @Transactional(readOnly = true)
    public List<EnergyAlert> listAlerts(
            String householdId, String status) {

        if (status == null || status.isBlank()) {
            return repository
                    .findByHouseholdIdOrderByCreatedAtDesc(householdId);
        }

        String normalizedStatus = normalizeAndValidate(
                status, ALERT_STATUSES, "status");

        return repository
                .findByHouseholdIdAndStatusOrderByCreatedAtDesc(
                        householdId, normalizedStatus);
    }

    // UPDATE : modifier une alerte
    @Transactional
    public EnergyAlert updateAlert(
            Long id, EnergyAlertRequest request) {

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

        return repository.save(alert);
    }

    // UPDATE : modifier uniquement le statut
    @Transactional
    public EnergyAlert updateAlertStatus(Long id, String status) {

        EnergyAlert alert = getAlert(id);

        alert.setStatus(normalizeAndValidate(
                status, ALERT_STATUSES, "status"));

        return repository.save(alert);
    }

    // DELETE : supprimer une alerte
    @Transactional
    public void deleteAlert(Long id) {
        repository.delete(getAlert(id));
    }

    // VALIDATION : vérifier severity et status
    private static String normalizeAndValidate(
            String value, Set<String> allowed, String field) {

        String normalized = value == null
                ? ""
                : value.trim().toUpperCase(Locale.ROOT);

        if (!allowed.contains(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid " + field + " value");
        }

        return normalized;
    }

    // ERREUR : alerte introuvable
    private static ResponseStatusException notFound(Long id) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Energy alert not found: " + id);
    }
}
