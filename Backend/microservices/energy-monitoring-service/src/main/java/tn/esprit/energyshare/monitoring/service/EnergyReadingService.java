
package tn.esprit.energyshare.monitoring.service;

import org.springframework.stereotype.Service;
import tn.esprit.energyshare.monitoring.dto.EnergyReadingRequest;
import tn.esprit.energyshare.monitoring.entity.EnergyReading;
import tn.esprit.energyshare.monitoring.repository.EnergyReadingRepository;
import java.util.List;
import java.time.LocalDate;
import tn.esprit.energyshare.monitoring.service.EnergyBalanceService;
@Service
public class EnergyReadingService {

    private final EnergyReadingRepository repository;

    public EnergyReadingService(EnergyReadingRepository repository) {
        this.repository = repository;
    }

    // CREATE : enregistrer une nouvelle mesure énergétique
    public EnergyReading create(EnergyReadingRequest request) {

        // Vérifier si une mesure existe déjà pour ce foyer et cette date
        if (repository.existsByHouseholdIdAndReadingDate(
                request.householdId(),
                request.readingDate())) {

            throw new IllegalArgumentException(
                    "Une mesure existe déjà pour ce foyer à cette date."
            );
        }

        // Créer l'entité à partir des données du DTO
        EnergyReading reading = new EnergyReading(
                request.householdId(),
                request.readingDate(),
                request.productionKwh(),
                request.consumptionKwh()
        );

        // Enregistrer dans la base de données
        return repository.save(reading);
    }



    // READ 1 : récupérer toutes les mesures énergétiques
    public List<EnergyReading> getAll() {
        return repository.findAll();
    }

    // READ 2 : récupérer une mesure par son identifiant
    public EnergyReading getById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Mesure énergétique introuvable avec l'id : " + id
                ));
    }


    // UPDATE : modifier une mesure énergétique
    public EnergyReading update(Long id, EnergyReadingRequest request) {

        // Vérifier que la mesure existe
        EnergyReading reading = getById(id);

        // Vérifier qu'une autre mesure ne possède pas le même foyer et la même date
        if (repository.existsByHouseholdIdAndReadingDateAndIdNot(
                request.householdId(),
                request.readingDate(),
                id)) {

            throw new IllegalArgumentException(
                    "Une autre mesure existe déjà pour ce foyer à cette date."
            );
        }

        // Modifier les informations de la mesure
        reading.setHouseholdId(request.householdId());
        reading.setReadingDate(request.readingDate());
        reading.setProductionKwh(request.productionKwh());
        reading.setConsumptionKwh(request.consumptionKwh());

        // Enregistrer les modifications
        return repository.save(reading);
    }


    // DELETE : supprimer une mesure énergétique
    public void delete(Long id) {

        // Vérifier que la mesure existe
        EnergyReading reading = getById(id);

        // Supprimer la mesure de la base de données
        repository.delete(reading);
    }

    public List<EnergyReading> getByHouseholdAndPeriod(
            String householdId,
            LocalDate from,
            LocalDate to) {

        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("Période invalide.");
        }

        return repository
                .findByHouseholdIdAndReadingDateBetweenOrderByReadingDateAsc(
                        householdId, from, to
                );
    }



}
