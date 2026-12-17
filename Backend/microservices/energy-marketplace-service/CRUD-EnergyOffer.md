# EnergyShare · CRUD des offres d’énergie

**Marketplace · Étape 1.3 · Guide technique et scénario de soutenance**

Une offre représente une quantité d’énergie qu’un foyer propose à un prix par kWh, dans une zone et sur une période données. EnergyShare simule les échanges. Le parcours ci-dessous suit un vendeur qui publie 10 kWh, modifie son offre puis l’annule.

**Quelle route utiliser dans React ou dans le RAG ?** Utiliser `GET /api/offers/available` pour chercher de l’énergie réservable. Pour « Mes offres », utiliser `GET /api/offers/household/{householdId}`. Cette seconde route inclut les offres annulées. Le contrôle du propriétaire par Keycloak reste à intégrer.

## 1. Contrat HTTP

| Méthode et chemin | Résultat en cas de succès |
| --- | --- |
| `POST /api/offers` | `201` avec l’offre créée et son identifiant |
| `GET /api/offers` | `200` avec toutes les offres, tous statuts confondus |
| `GET /api/offers/{id}` | `200` avec le détail, y compris après annulation |
| `GET /api/offers/household/{householdId}` | `200` avec l’historique du foyer vendeur |
| `GET /api/offers/available` | `200` avec les offres réservables qui respectent les filtres |
| `PUT /api/offers/{id}` | `200` avec l’offre mise à jour |
| `DELETE /api/offers/{id}` | `204` sans corps de réponse. L’offre passe à `CANCELLED` |

Les listes vides retournent `[]`. Le service ne garantit aucun ordre et ne propose pas encore de pagination.

- **Via la Gateway**, utiliser [http://localhost:8090](http://localhost:8090). [Swagger UI](http://localhost:8090/swagger-ui.html) et [la description OpenAPI de Marketplace](http://localhost:8090/marketplace/v3/api-docs) sont les points d’entrée configurés.
- **En accès direct**, utiliser [http://localhost:8083](http://localhost:8083) pour isoler un problème de routage.
- Les corps de `POST` et de `PUT` utilisent `Content-Type: application/json`. Les dates suivent le format ISO local `yyyy-MM-ddTHH:mm:ss`, sans décalage horaire. Le service compare les dates à l’heure locale de sa JVM.

## 2. Démonstration dans Postman ou Swagger

Préparer MongoDB, Eureka, Marketplace et Monitoring. Démarrer aussi la Gateway pour utiliser le port 8090. Choisir un foyer et une période pour lesquels Monitoring dispose d’un surplus suffisant. **Remplacer `H001` et les dates d’exemple** dans tout le scénario. La fin de la période doit rester dans le futur.

### A. Publier 10 kWh

```http
POST /api/offers
Content-Type: application/json

{
  "sellerHouseholdId": "H001",
  "quantityKwh": 10,
  "pricePerKwh": 0.300,
  "zone": "Ariana",
  "startTime": "2027-06-15T14:00:00",
  "endTime": "2027-06-15T18:00:00"
}
```

Vérifier le code `201`, puis relever le champ `id` pour remplacer `{id}` dans les appels suivants. Le serveur initialise `status` à `ACTIVE` et `remainingKwh` à 10. Il renseigne aussi `createdAt` et `updatedAt`.

### B. Retrouver l’offre

```http
GET /api/offers/{id}
GET /api/offers/household/H001
GET /api/offers/available?zone=ariana&maxPrice=0.300&minQuantityKwh=5
GET /api/offers/available?startTime=2027-06-15T15:00:00&endTime=2027-06-15T17:00:00
```

Lancer ces requêtes séparément. L’offre doit apparaître dans les deux recherches. Avec `maxPrice=0.299`, elle disparaît des résultats.

### C. Modifier le volume et le prix

```http
PUT /api/offers/{id}
Content-Type: application/json

{
  "quantityKwh": 8,
  "pricePerKwh": 0.280,
  "zone": "Ariana",
  "startTime": "2027-06-15T14:00:00",
  "endTime": "2027-06-15T18:00:00"
}
```

Envoyer les cinq champs à chaque `PUT`, même si seul le prix change. Le vendeur est repris de l’offre existante. Après vérification du surplus, `quantityKwh` et `remainingKwh` valent 8. `createdAt` est conservé et `updatedAt` est actualisé.

### D. Annuler et vérifier l’historique

```http
DELETE /api/offers/{id}
GET /api/offers/{id}
GET /api/offers/household/H001
GET /api/offers/available
```

Le premier appel renvoie `204`. Les deux lectures suivantes permettent de retrouver l’offre `CANCELLED`. La dernière liste l’exclut. Un deuxième `DELETE` renvoie `409` car l’offre a déjà quitté le statut `ACTIVE`.

La suppression logique préserve le document et ses références. L’historique montre l’état courant de chaque offre conservée. Il ne contient pas toutes les versions successives du prix ou de la quantité.

## 3. Données et règles métier

La collection MongoDB `energy_offers` contient les champs de [EnergyOffer](src/main/java/tn/esprit/energyshare/marketplace/entity/EnergyOffer.java).

| Champ | Type Java | Règle |
| --- | --- | --- |
| `id` | `String` | Identifiant du document MongoDB |
| `sellerHouseholdId` | `String` | Identifiant du foyer vendeur, obligatoire et non blanc à la création. Distinct de l’identité utilisateur |
| `quantityKwh` | `Double` | Volume proposé, fini et strictement positif |
| `remainingKwh` | `Double` | Volume encore réservable, géré par le serveur |
| `pricePerKwh` | `BigDecimal` | Prix unitaire strictement positif, stocké en `Decimal128`. Les exemples utilisent le TND |
| `zone` | `String` | Zone obligatoire, espaces aux extrémités retirés |
| `startTime`, `endTime` | `LocalDateTime` | Début strictement antérieur à la fin. Fin strictement future à la création et à la modification |
| `status` | `OfferStatus` | `ACTIVE`, `CANCELLED`, `EXPIRED` ou `COMPLETED` |
| `createdAt`, `updatedAt` | `LocalDateTime` | Dates d’audit gérées par Spring Data ou par une mise à jour MongoDB directe |

### Disponibilité et filtres

MongoDB sélectionne les offres `ACTIVE` dont `endTime > maintenant` et `remainingKwh > 0`. Une offre future est donc réservable à l’avance. Le service applique ensuite en Java les filtres facultatifs, cumulés avec un ET logique.

| Paramètre | Condition |
| --- | --- |
| `zone` | Correspondance exacte après retrait des espaces extérieurs, sans distinction de casse. Une zone blanche est refusée |
| `maxPrice` | Plafond positif. Le prix égal au plafond est accepté |
| `minQuantityKwh` | Minimum fini et positif appliqué à la quantité **restante**. L’égalité est acceptée |
| `startTime` et `endTime` | Fournir les deux ou aucun. Début avant fin et fin future. L’offre doit couvrir toute la période demandée |

Une offre de 14 h à 18 h couvre une recherche de 15 h à 17 h. Elle ne couvre pas une recherche de 17 h à 19 h. Cette règle reprend celle du matching.

### Quand le vendeur peut-il modifier ou annuler ?

| État de l’offre | `PUT` ou `DELETE` |
| --- | --- |
| Active, période encore valide, toute la quantité disponible et aucune réservation bloquante | Autorisé sous réserve des autres validations |
| Réservation `PENDING` ou `CONFIRMED` | Refusé, même si la réservation ne porte que sur une partie du volume |
| Réservations uniquement annulées ou expirées | Possible si le volume a été entièrement restitué et l’offre reste active et valide |
| Quantité restante différente du volume publié de plus de `0.000001` kWh | Refusé pour éviter de réinitialiser une quantité engagée |
| Statut `CANCELLED`, `EXPIRED` ou `COMPLETED`, ou date de fin dépassée | Refusé |

**Exemple à présenter** — Sur une offre de 10 kWh, une réservation de 4 kWh laisse 6 kWh disponibles. Un autre acheteur peut encore voir l’offre, mais le vendeur ne peut plus la modifier ni l’annuler. Si la réservation en attente est annulée et que les 4 kWh sont restitués, le vendeur peut de nouveau agir tant que l’offre reste valide.

## 4. Fonctionnement interne

```mermaid
sequenceDiagram
    participant C as Client
    participant G as Gateway
    participant P as Marketplace
    participant M as Monitoring
    participant D as MongoDB
    C->>G: POST /api/offers
    G->>P: Transmettre l’offre
    P->>P: Valider les champs
    P->>M: GET /api/internal/energy/surplus
    M-->>P: Foyer et surplus disponible
    alt Surplus suffisant
        P->>D: Sauvegarder l’offre ACTIVE
        D-->>P: Offre avec identifiant
        P-->>G: 201 Created
    else Surplus insuffisant
        P-->>G: 409 Conflict
    end
    G-->>C: Transmettre la réponse
```

**Communication synchrone.** À la création et à la modification, [MonitoringClient](src/main/java/tn/esprit/energyshare/marketplace/client/MonitoringClient.java) utilise OpenFeign et le nom Eureka `energy-monitoring-service`. Il envoie `householdId`, `startTime` et `endTime`. [MonitoringVerificationService](src/main/java/tn/esprit/energyshare/marketplace/service/MonitoringVerificationService.java) vérifie que le foyer retourné correspond et que le surplus est fini, positif ou nul et suffisant. L’annulation ne dépend pas de Monitoring.

**Écritures concurrentes.** Un vendeur lit une offre de 10 kWh et demande de passer à 15 kWh. Pendant l’appel à Monitoring, un acheteur réserve 4 kWh. Une sauvegarde aveugle risquerait de remplacer les 6 kWh restants par 15. Pour éviter cet écrasement, `applyChange` utilise `MongoTemplate.findAndModify`. MongoDB vérifie dans la même opération l’identifiant, le statut actif, la date de fin encore valide, la quantité restante lue et `updatedAt`. Si le document ne correspond plus, Marketplace renvoie `409`. Le client doit relire l’offre avant de réessayer.

Cette protection concerne l’écriture d’un document. La lecture des réservations et l’appel à Monitoring restent des opérations séparées. Le contrôle utilise l’état lu par le serveur au début de la requête. Il ne détecte pas forcément une ancienne version déjà affichée dans le navigateur avant le `PUT`.

**Audit.** Les sauvegardes classiques utilisent `@CreatedDate` et `@LastModifiedDate`. Les écritures directes par `MongoTemplate` utilisent `currentDate("updatedAt")` pour actualiser la date, notamment lors des réservations et restitutions.

### Où retrouver le code ?

| Fichier | Responsabilité |
| --- | --- |
| [EnergyOfferController](src/main/java/tn/esprit/energyshare/marketplace/controller/EnergyOfferController.java) | Routes HTTP, paramètres et réponses |
| [CreateOfferRequest](src/main/java/tn/esprit/energyshare/marketplace/dto/CreateOfferRequest.java) et [UpdateOfferRequest](src/main/java/tn/esprit/energyshare/marketplace/dto/UpdateOfferRequest.java) | Champs acceptés à la création et à la modification |
| [EnergyOfferService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyOfferService.java) | Validations, recherche, `getEditableOffer`, `applyChange` et annulation |
| [EnergyOfferRepository](src/main/java/tn/esprit/energyshare/marketplace/repository/EnergyOfferRepository.java) | Consultation par vendeur et présélection des offres disponibles |
| [EnergyReservationRepository](src/main/java/tn/esprit/energyshare/marketplace/repository/EnergyReservationRepository.java) | Vérification des réservations bloquantes avec `existsByOfferIdAndStatusIn` |
| [EnergyReservationService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyReservationService.java) | Décrément et restitution des kWh |
| [GlobalExceptionHandler](src/main/java/tn/esprit/energyshare/marketplace/exception/GlobalExceptionHandler.java) | Transformation des exceptions métier en réponses HTTP |

## 5. Diagnostic des erreurs

| HTTP | Cause possible | Vérification conseillée |
| --- | --- | --- |
| `400` | Prix ou volume invalide, champ obligatoire absent, zone blanche, dates incohérentes | Comparer le corps au modèle de création ou de modification. Vérifier les deux dates du filtre |
| `404` | Offre introuvable | Reprendre l’identifiant renvoyé par `POST` |
| `409` | Offre expirée, annulée, réservée, modifiée entre-temps ou surplus insuffisant | Relire l’offre et contrôler les réservations et le surplus |
| `422` | Monitoring a renvoyé `404` pour les données demandées | Vérifier le foyer et la période dans Monitoring |
| `502` | Réponse incohérente ou autre erreur Feign de Monitoring | Vérifier `householdId`, `surplusKwh` et les journaux du service |
| `503` | Monitoring injoignable lors de l’appel ou service indisponible via la Gateway | Vérifier les instances Eureka et tester le port direct |

Exemple de réponse `409` produite par le gestionnaire d’exceptions métier quand une réservation bloque l’opération.

```json
{
  "message": "Offer has reserved energy"
}
```

Les erreurs émises par `ResponseStatusException` ou la Gateway peuvent avoir un autre format.

## 6. Tests et limites

Depuis le dossier qui contient ce guide, avec Java 17 et le wrapper Maven, exécuter dans PowerShell la commande suivante.

```powershell
.\mvnw.cmd "-Dtest=EnergyOfferCrudTest,MarketplaceModelTest" test
```

Les derniers rapports Maven disponibles indiquent **9 tests réussis, sans échec ni erreur**.

- [EnergyOfferCrudTest](src/test/java/tn/esprit/energyshare/marketplace/EnergyOfferCrudTest.java) couvre sept scénarios avec MockMvc, dont la création, l’historique, les filtres, l’annulation, les conflits et les offres absentes.
- [MarketplaceModelTest](src/test/java/tn/esprit/energyshare/marketplace/MarketplaceModelTest.java) couvre l’audit des dates et la copie du vendeur et du prix dans une réservation.

Les tests simulent les dépendances externes. Avant la soutenance, vérifier séparément les points suivants.

- [ ] Rejouer le scénario de la section 2 via la Gateway, avec MongoDB et Monitoring réels.
- [ ] Vérifier qu’une offre réservée renvoie `409` sur `PUT` et `DELETE`, puis qu’une restitution complète lève le blocage.
- [ ] Tester deux requêtes concurrentes et vérifier en base que la réservation n’a pas été écrasée.
- [ ] Contrôler les documents existants, car les nouveaux champs d’audit et le stockage du prix en `Decimal128` ne migrent pas automatiquement les anciennes données.

La [confirmation des réservations](CRUD-EnergyReservation.md) gère désormais la clôture des offres entièrement vendues. Le [traitement planifié](Expiration-Automatique.md) passe les offres actives échues à `EXPIRED`.

Depuis l’étape 1.7, le [contrôle du surplus cumulé](Regles-Metier-Matching.md) tient compte des autres offres du foyer qui se chevauchent. La création et la modification exigent désormais MongoDB transactionnel. Monitoring renvoie actuellement 5 kWh fixes. Pour rejouer les exemples de 10 puis 8 kWh ci-dessus, prévoir davantage de surplus ou réduire les quantités à 5 puis 4 kWh et adapter le filtre.

### Points à présenter comme travaux à venir

- **Identité** — Le foyer est fourni par le client. Keycloak et la vérification du propriétaire restent à intégrer.
- **Volume de données** — Si le catalogue grandit, déplacer les filtres facultatifs vers MongoDB et ajouter une pagination.
