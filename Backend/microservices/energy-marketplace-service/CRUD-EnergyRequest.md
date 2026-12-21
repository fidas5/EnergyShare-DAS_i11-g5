# EnergyShare · CRUD des demandes d’énergie

**Marketplace · Étape 1.4 · Guide technique et scénario de soutenance**

Un foyer acheteur indique la quantité recherchée, son prix plafond par kWh, sa zone et la période à couvrir. Une demande peut être satisfaite par plusieurs offres. Chaque réservation liée à la demande réduit le besoin restant.

**Règle à retenir** — Une demande de 10 kWh dont 6 sont déjà réservés reste visible pour les 4 kWh manquants. Le foyer peut compléter sa demande, mais il ne peut plus changer ses conditions ni l’annuler tant que les réservations l’engagent.

Voir aussi le [guide du CRUD des offres](CRUD-EnergyOffer.md).

## 1. Routes HTTP

Utiliser [la Gateway sur le port 8090](http://localhost:8090) pour le frontend, [Swagger UI](http://localhost:8090/swagger-ui.html) pour explorer les routes ou [Marketplace sur le port 8083](http://localhost:8083) pour un test direct. Les chemins ci-dessous sont identiques dans les deux cas.

| Méthode et chemin | Rôle | Succès |
| --- | --- | --- |
| `POST /api/requests` | Publier un besoin | `201` avec la demande et son `id` |
| `GET /api/requests` | Consulter toutes les demandes, historique compris | `200` avec une liste |
| `GET /api/requests/{id}` | Consulter une demande précise | `200` avec la demande |
| `GET /api/requests/household/{householdId}` | Afficher « Mes demandes » pour un foyer acheteur | `200` avec une liste |
| `GET /api/requests/available` | Rechercher les besoins encore à couvrir | `200` avec une liste |
| `PUT /api/requests/{id}` | Remplacer les cinq champs modifiables | `200` avec la demande modifiée |
| `DELETE /api/requests/{id}` | Annuler en conservant le document | `204` sans corps |

Les listes sans résultat renvoient `[]`. L’API ne garantit ni ordre ni pagination. Pour suggérer des offres à un acheteur, utiliser la route de matching existante `GET /api/matching/requests/{requestId}/offers`.

## 2. Démonstration dans Postman ou Swagger

Voir le [guide du matching](Regles-Metier-Matching.md) pour un exemple compatible avec les 5 kWh simulés par foyer dans Monitoring et une explication des champs `estimatedTotal` et `fullyCovered`.

Démarrer Marketplace et MongoDB, ainsi qu’Eureka et la Gateway pour passer par le port 8090. Configurer `Content-Type: application/json` pour les écritures. Les exemples utilisent des identifiants fictifs. Remplacer les dates par un créneau dont la fin est future. Les dates sont locales à la JVM, sans décalage horaire.

### Parcours A · Créer, modifier puis annuler

**1. Créer une demande** avec `POST /api/requests`.

```json
{
  "buyerHouseholdId": "H002",
  "requestedKwh": 10,
  "maxPrice": 0.350,
  "zone": "Ariana",
  "startTime": "2027-06-15T14:00:00",
  "endTime": "2027-06-15T18:00:00"
}
```

Vérifier `201`, `status = OPEN` et `reservedKwh = 0`. Copier la valeur du champ `id` dans les appels suivants. Le service enregistre un besoin d’achat sans interroger le surplus de production du foyer.

**2. Lire la demande et tester les filtres** en envoyant séparément ces requêtes.

```http
GET /api/requests/{id}
GET /api/requests/household/H002
GET /api/requests/available?zone=ariana&minRemainingKwh=10
```

Le dernier appel doit inclure la demande. Un seuil de 11 kWh l’exclut.

**3. Modifier** avec `PUT /api/requests/{id}`. Fournir les cinq champs, même si un seul a changé.

```json
{
  "requestedKwh": 8,
  "maxPrice": 0.320,
  "zone": "Ariana",
  "startTime": "2027-06-15T14:00:00",
  "endTime": "2027-06-15T17:00:00"
}
```

Vérifier `200`, le volume de 8 kWh, le même acheteur et la même date de création. Le filtre précédent de 10 kWh ne doit plus inclure cette demande.

**4. Annuler** avec `DELETE /api/requests/{id}`. Vérifier `204`, puis relire la demande. Son statut devient `CANCELLED`. Elle reste dans l’historique du foyer et disparaît de `/available`. Un second `DELETE` renvoie `409`. La suppression logique conserve le dernier état du document, sans journal des versions précédentes.

### Parcours B · Couvrir un besoin avec plusieurs offres

Recréer la demande initiale de 10 kWh et utiliser son **nouvel identifiant**. Préparer deux offres actives d’autres foyers, à Ariana, couvrant toute la période. Pour les réservations transactionnelles, MongoDB doit prendre en charge les transactions, par exemple avec un replica set.

| Offre | Quantité disponible | Prix par kWh | Quantité suggérée |
| --- | ---: | ---: | ---: |
| A | 6 kWh | 0,280 TND | 6 kWh |
| B | 7 kWh | 0,310 TND | 4 kWh |

Avec ces deux seules offres compatibles, `GET /api/matching/requests/{requestId}/offers` propose d’abord A, puis B. Le matching trie par prix croissant, puis par identifiant en cas d’égalité. Il exclut les offres du foyer acheteur. Une suggestion ne réserve aucune énergie.

Envoyer `POST /api/reservations` avec les véritables identifiants de A et de la nouvelle demande.

```json
{
  "offerId": "ID_OFFRE_A",
  "requestId": "ID_DEMANDE",
  "buyerHouseholdId": "H002",
  "reservedKwh": 6
}
```

Relire la demande, puis tester `PUT` et `DELETE` avec le même identifiant. Les deux opérations doivent renvoyer `409`. Refaire le matching, puis réserver 4 kWh de B en changeant `offerId` et `reservedKwh`.

| Étape | `reservedKwh` | Besoin restant | Statut | Visible dans `/available` |
| --- | ---: | ---: | --- | --- |
| Création | 0 | 10 | `OPEN` | Oui |
| Réservation A | 6 | 4 | `PARTIALLY_FULFILLED` | Oui |
| Réservation B | 10 | 0 | `FULFILLED` | Non |
| Annulation de B en attente | 6 | 4 | `PARTIALLY_FULFILLED` | Oui |
| Annulation de A en attente | 0 | 10 | `OPEN` | Oui |

Pour tester les deux dernières lignes, envoyer `DELETE /api/reservations/{reservationId}` pour chaque réservation encore `PENDING`, dans l’ordre indiqué. Ce scénario suppose que le créneau reste valide. Une réservation directe sans `requestId` ne modifie aucune demande.

**Attention à `FULFILLED`** — Ce statut indique que la quantité demandée est entièrement réservée. La confirmation de la transaction financière est une étape distincte.

## 3. Modèle et contrôles

La collection MongoDB `energy_requests` contient les champs de [EnergyRequest](src/main/java/tn/esprit/energyshare/marketplace/entity/EnergyRequest.java).

| Champ | Type Java | Responsabilité |
| --- | --- | --- |
| `id` | `String` | Identifiant du document |
| `buyerHouseholdId` | `String` | Foyer acheteur obligatoire et non blanc à la création. Le `PUT` ne le change pas |
| `requestedKwh` | `Double` | Quantité totale, finie et strictement positive |
| `reservedKwh` | `Double` | Cumul des réservations liées, initialisé à zéro et géré par le serveur |
| `maxPrice` | `BigDecimal` | Plafond par kWh strictement positif, enregistré en `Decimal128`. Le prix d’une offre peut égaler ce plafond |
| `zone` | `String` | Obligatoire, sans espaces extérieurs après sauvegarde |
| `startTime`, `endTime` | `LocalDateTime` | Début strictement avant la fin, fin strictement future. Le début peut déjà être passé |
| `status` | `RequestStatus` | État métier géré par le serveur |
| `createdAt`, `updatedAt` | `LocalDateTime` | Dates de création et de dernière écriture |

### Disponibilité

MongoDB présélectionne les demandes `OPEN` et `PARTIALLY_FULFILLED` dont la fin est future. Le service vérifie ensuite que `requestedKwh - reservedKwh > 0` et applique les filtres facultatifs en Java.

| Filtre | Exemple | Règle |
| --- | --- | --- |
| `zone` | `Ariana` | Correspondance exacte sans distinction de casse ni espaces extérieurs. Une zone blanche est refusée |
| `minRemainingKwh` | `4` | Nombre fini strictement positif. Le besoin restant doit être supérieur ou égal à ce seuil |

Les deux critères se cumulent. La réponse conserve les champs de l’entité. Pour afficher le besoin restant dans React, soustraire `reservedKwh` de `requestedKwh`. La réponse de matching expose directement `remainingNeedKwh`.

### Modification et annulation

```mermaid
flowchart TD
    A[PUT ou DELETE] --> B{Demande existante ?}
    B -->|Non| C[404]
    B -->|Oui| D{OPEN et fin future ?}
    D -->|Non| E[409]
    D -->|Oui| F{Solde nul et aucune réservation bloquante ?}
    F -->|Non| E
    F -->|Oui| G{Écriture conditionnelle réussie ?}
    G -->|Non| E
    G -->|Oui| H[PUT 200 ou DELETE 204]
```

Le diagramme suppose un corps de `PUT` valide. Les règles suivantes protègent le besoin et les engagements déjà pris.

1. Seule une demande `OPEN` dont la période reste valide est modifiable ou annulable. Les statuts `PARTIALLY_FULFILLED`, `FULFILLED`, `CANCELLED` et `EXPIRED` bloquent les deux opérations.
2. Le solde réservé doit être fini et nul à `0,000001` kWh près, pour tenir compte des arrondis après restitution. Toute réservation liée `PENDING` ou `CONFIRMED` bloque aussi l’écriture, même si le cumul semble nul.
3. `MongoTemplate.findAndModify` vérifie dans la même écriture l’identifiant, le statut, la fin du créneau, la quantité réservée et `updatedAt`. Si une réservation change le document entre la lecture et l’écriture, la requête peut ainsi échouer avec `409` au lieu d’écraser le changement. Le client doit relire la demande.
4. Dans l’autre sens, une réservation liée contrôle la date de fin et vérifie aussi `updatedAt` lors de l’écriture. Cela évite de réserver sur la base de conditions récemment modifiées. La mise à jour directe renseigne `updatedAt` via `currentDate`.

Cette protection porte sur le document lu par le serveur pendant la requête. Elle ne détecte pas toutes les modifications survenues avant l’envoi d’un ancien formulaire par le navigateur.

## 4. Erreurs à reconnaître

| HTTP | Cas typique | Réaction du client |
| --- | --- | --- |
| `400` | Données invalides, période incohérente ou seuil négatif | Corriger les champs. Un `PUT` incomplet est refusé |
| `404` | Identifiant de demande introuvable | Reprendre le champ `id` du `POST` |
| `409` | Demande échue, réservée, annulée ou modifiée pendant l’opération | Relire le détail et contrôler les réservations avant une nouvelle tentative |

Exemple de réponse à une tentative d’annulation d’une demande partiellement couverte.

```json
{
  "message": "Only open, unexpired requests can be changed"
}
```

## 5. Repères dans le code

| Classe | Rôle |
| --- | --- |
| [EnergyRequestController](src/main/java/tn/esprit/energyshare/marketplace/controller/EnergyRequestController.java) | Sept routes HTTP et paramètres |
| [CreateRequestDTO](src/main/java/tn/esprit/energyshare/marketplace/dto/CreateRequestDTO.java) et [UpdateRequestDTO](src/main/java/tn/esprit/energyshare/marketplace/dto/UpdateRequestDTO.java) | Champs acceptés à la création et au remplacement |
| [EnergyRequestService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyRequestService.java) | Validation commune, filtres et contrôle des écritures |
| [EnergyRequestRepository](src/main/java/tn/esprit/energyshare/marketplace/repository/EnergyRequestRepository.java) | Historique du foyer et recherche par statuts et date |
| [EnergyReservationRepository](src/main/java/tn/esprit/energyshare/marketplace/repository/EnergyReservationRepository.java) | Détection des réservations bloquantes |
| [EnergyReservationService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyReservationService.java) | Mise à jour du cumul et du statut lors des réservations et restitutions |
| [EnergyMatchingService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyMatchingService.java) | Suggestions d’offres compatibles selon le besoin restant |
| [GlobalExceptionHandler](src/main/java/tn/esprit/energyshare/marketplace/exception/GlobalExceptionHandler.java) | Réponses HTTP aux exceptions métier |

## 6. Tests et points à vérifier avant la soutenance

Avec Java 17, depuis le dossier de ce guide, exécuter dans PowerShell la commande suivante.

```powershell
.\mvnw.cmd "-Dtest=EnergyRequestCrudTest,EnergyOfferCrudTest,MarketplaceModelTest" test
```

Lors de l’étape 1.4, les **21 tests ciblés** ont réussi, sans erreur ni échec. Les [12 tests des demandes](src/test/java/tn/esprit/energyshare/marketplace/EnergyRequestCrudTest.java) couvrent notamment les validations, l’historique, les filtres, les statuts bloquants, un conflit simulé et le refus d’une réservation liée à une demande échue. Les [7 tests des offres](src/test/java/tn/esprit/energyshare/marketplace/EnergyOfferCrudTest.java) et les [2 tests du modèle](src/test/java/tn/esprit/energyshare/marketplace/MarketplaceModelTest.java) complètent cette vérification.

- [ ] Rejouer les deux parcours avec la Gateway et MongoDB réels. Les tests ciblés emploient des doublures pour la persistance.
- [ ] Vérifier les accès concurrents en lançant une réservation et une modification simultanées sur une base de test.
- [ ] Examiner les documents anciens. Le code ne migre pas les prix déjà enregistrés ni les données d’audit manquantes.
- [ ] Relier le foyer à l’utilisateur authentifié avec Keycloak. L’identifiant fourni par le client ne prouve pas la propriété du foyer.
- [x] [Expiration automatique](Expiration-Automatique.md) des demandes ouvertes ou partiellement couvertes. Dès l’échéance, la date bloque les nouvelles réservations et modifications, même avant le prochain passage.
