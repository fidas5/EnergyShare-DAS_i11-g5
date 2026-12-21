# EnergyShare · Règles métier et matching

**Marketplace · Étape 1.7 · Guide technique et démonstration**

Le matching répond à une question de l’acheteur. Quelles offres peuvent couvrir le reste de mon besoin, en commençant par les moins chères, et combien coûteraient les quantités proposées ?

**Une suggestion ne bloque aucun kWh.** Le serveur vérifie de nouveau les conditions lors du `POST /api/reservations`. Le stock ou le prix peut avoir changé entre les deux appels.

Guides associés · [Offres](CRUD-EnergyOffer.md) · [Demandes](CRUD-EnergyRequest.md) · [Réservations](CRUD-EnergyReservation.md) · [Expiration automatique](Expiration-Automatique.md)

## 1. Interroger le matching

Depuis [la Gateway](http://localhost:8090) ou [Marketplace](http://localhost:8083), envoyer cette requête sans corps en remplaçant `{requestId}` par l’identifiant MongoDB de la demande.

```http
GET /api/matching/requests/{requestId}/offers
```

### Exemple de résultat

Le foyer H002 demande 4 kWh à Ariana, de 14 h à 18 h, à 0,350 TND/kWh maximum. Les offres A, B et C de trois autres foyers couvrent tout le créneau.

| Offre | Disponible | Prix/kWh | Quantité suggérée | Coût |
| --- | ---: | ---: | ---: | ---: |
| A | 1 kWh | 0,200 | 1 kWh | 0,200 TND |
| B | 2 kWh | 0,250 | 2 kWh | 0,500 TND |
| C | 2 kWh | 0,350 | 1 kWh | 0,350 TND |
| **Total proposé** | | | **4 kWh** | **1,050 TND** |

```json
{
  "requestId": "D1",
  "requestedKwh": 4.0,
  "alreadyReservedKwh": 0.0,
  "remainingNeedKwh": 4.0,
  "proposedKwh": 4.0,
  "missingKwh": 0.0,
  "estimatedTotal": 1.050,
  "fullyCovered": true,
  "matches": [
    {"offerId":"A","sellerHouseholdId":"H001","pricePerKwh":0.200,"availableKwh":1.0,"suggestedKwh":1.0},
    {"offerId":"B","sellerHouseholdId":"H003","pricePerKwh":0.250,"availableKwh":2.0,"suggestedKwh":2.0},
    {"offerId":"C","sellerHouseholdId":"H004","pricePerKwh":0.350,"availableKwh":2.0,"suggestedKwh":1.0}
  ]
}
```

| Champ | Comment le lire dans React ou dans le RAG |
| --- | --- |
| `requestedKwh` | Besoin initial |
| `alreadyReservedKwh` | Quantité déjà bloquée via des réservations liées à cette demande |
| `remainingNeedKwh` | Besoin initial moins le volume déjà réservé, avant la proposition |
| `proposedKwh` | Somme des volumes proposés maintenant |
| `missingKwh` | Partie encore introuvable après application de la proposition |
| `estimatedTotal` | Somme des produits `suggestedKwh × pricePerKwh`. Les réservations précédentes sont exclues |
| `fullyCovered` | Vrai si la proposition couvre tout le besoin restant. Le statut de la demande ne change pas |
| `matches` | Offres classées. Afficher `availableKwh` comme stock et utiliser `suggestedKwh` pour réserver |

Si seule A est disponible, la réponse vaut `200` avec 1 kWh proposé, 3 kWh manquants, `estimatedTotal = 0.20` et `fullyCovered = false`. Sans offre compatible, la liste est vide et le coût estimé vaut zéro. Le coût est indicatif, exprimé dans l’unité monétaire des offres. Le calcul final appartient au microservice Transaction.

## 2. Algorithme et critères

```mermaid
flowchart TD
    A[Charger la demande] --> B{Demande éligible ?}
    B -->|Non| C[404 si absente ou 409 si indisponible]
    B -->|Oui| D[Calculer le besoin restant]
    D --> E[Présélectionner les offres actives avec stock et fin future]
    E --> F[Contrôler vendeur, zone, prix et créneau]
    F --> G[Trier par prix puis identifiant]
    G --> H[Prendre au maximum le besoin restant]
    H --> I{Besoin positif et autre offre ?}
    I -->|Oui| H
    I -->|Non| J[Retourner la proposition, le manque et le coût]
```

[MarketplaceRules](src/main/java/tn/esprit/energyshare/marketplace/service/MarketplaceRules.java) regroupe les contrôles partagés par le matching et la réservation liée à une demande.

- **Demande** — `OPEN` ou `PARTIALLY_FULFILLED`, données valides, fin future et besoin restant strictement positif.
- **Offre** — `ACTIVE`, volume restant fini et positif, prix positif, vendeur et zone renseignés, période valide et non échue.
- **Foyers** — Le vendeur doit être différent de l’acheteur. Lors de la réservation, le foyer acheteur doit également correspondre au propriétaire de la demande.
- **Zone** — Comparaison exacte après retrait des espaces extérieurs, sans distinction de casse. Les zones « Ariana » et « ariana » correspondent.
- **Prix** — Le prix unitaire peut égaler le plafond. Une offre à 0,351 est exclue si le plafond vaut 0,350.
- **Période** — Début de l’offre au plus tard au début du besoin, fin de l’offre au plus tôt à la fin du besoin. Une offre de 15 h à 18 h ne couvre pas un besoin de 14 h à 18 h.

[EnergyMatchingService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyMatchingService.java) traite les offres par prix croissant puis par identifiant croissant en cas d’égalité. Pour chaque offre, il prend le minimum entre le stock et le besoin encore à couvrir. Cette stratégie gloutonne minimise le coût du volume proposé lorsque les kWh sont divisibles, les prix unitaires fixes et les offres interchangeables sur tout le créneau. Elle ne combine pas deux demi-créneaux et ne garantit pas le moins de vendeurs possible.

Les calculs du besoin, des propositions, du prix estimé et des soldes à la réservation ou à la restitution passent par `BigDecimal`. Les quantités restent stockées en `Double` pour conserver le modèle actuel. Le cas `0,3 − 0,1 − 0,2` aboutit à zéro dans le test. La conversion ne corrige pas les anciens soldes déjà imprécis.

## 3. Empêcher la publication multiple du même surplus

**Limite du projet actuel.** [EnergySurplusQueryServiceImpl](../energy-monitoring-service/src/main/java/tn/esprit/energyshare/monitoring/service/impl/EnergySurplusQueryServiceImpl.java) retourne actuellement **5 kWh fixes**. Les exemples ci-dessous utilisent cette simulation. Le calcul depuis les mesures PostgreSQL reste à réaliser côté Monitoring.

À la création et au `PUT`, [EnergyOfferService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyOfferService.java) additionne la quantité proposée et les volumes initiaux des offres du même foyer encore pertinentes. [MonitoringVerificationService](src/main/java/tn/esprit/energyshare/marketplace/service/MonitoringVerificationService.java) compare ce cumul au surplus retourné par Monitoring pour le créneau demandé.

| Offre existante | Traitement |
| --- | --- |
| `ACTIVE` en cours ou future avec chevauchement | Compter `quantityKwh`, même si une partie est déjà réservée |
| `COMPLETED` avec chevauchement et fin future | Compter l’énergie déjà vendue |
| `CANCELLED`, `EXPIRED` ou fin dépassée | Ignorer |
| Même identifiant que l’offre modifiée | Exclure l’ancienne quantité avant de compter la nouvelle |
| Autre foyer ou créneau disjoint | Ignorer |

**Convention retenue** — Les créneaux sont de la forme `[début, fin[`. Une offre finissant à 16 h ne chevauche pas une offre qui commence à 16 h. Un chevauchement partiel compte pour la totalité du volume de l’offre existante. Ce choix prudent peut refuser une publication réalisable si la production se répartit différemment dans le temps. Le modèle ne fournit aucune courbe de puissance pour répartir les kWh.

Pour un même foyer, avec une offre initiale de 3 kWh de 14 h à 16 h et un surplus de 5 kWh, essayer chaque ligne séparément.

| Opération | Cumul contrôlé | Résultat |
| --- | ---: | --- |
| Ajouter 2 kWh de 15 h à 17 h | 5 | Autorisé |
| Ajouter 3 kWh de 15 h à 17 h | 6 | `409` |
| Ajouter 5 kWh de 16 h à 18 h | 5 | Autorisé |
| Remplacer les 3 kWh initiaux par 4 kWh sans autre offre | 4 | Autorisé si l’offre reste modifiable |

Le plafond est évalué sur le créneau proposé avec la réponse disponible au moment de l’appel. Une baisse de production ultérieure ne modifie pas automatiquement les offres existantes.

## 4. Protéger les écritures simultanées

**Deux publications du même foyer.** Deux documents d’offre différents peuvent être créés simultanément. Une lecture du cumul seule ne les empêche pas de valider chacun le même surplus. La transaction MongoDB de publication incrémente donc une révision commune dans `marketplace_seller_revisions`, sous la clé `seller:<identifiant du foyer>`. Deux transactions concurrentes du même vendeur écrivent ainsi sur le même document. En cas de conflit, l’une doit recommencer avec le cumul actualisé. Cette protection s’applique au foyer entier, y compris quand deux publications simultanées concernent des créneaux différents.

**Deux acheteurs sur la même offre.** [EnergyReservationService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyReservationService.java) vérifie le solde avant la réservation puis exige que la quantité lue, le statut, la date de modification et la validité de l’offre correspondent toujours à l’écriture. Le cumul de la demande et le stock de l’offre participent à la même transaction MongoDB. Un conflit annule les changements de la tentative perdante.

```mermaid
sequenceDiagram
    participant A as Acheteur A
    participant M as Marketplace
    participant D as MongoDB
    participant B as Acheteur B
    A->>M: Réserver 4 kWh
    B->>M: Réserver 4 kWh
    M->>D: Deux transactions pour 5 kWh disponibles
    D-->>M: Une seule réservation validée, reste 1 kWh
    M-->>A: 201 pour le gagnant dans cet exemple
    M-->>B: 409 et invitation à relire le stock
```

Le gagnant dépend de l’ordre réel des écritures. [GlobalExceptionHandler](src/main/java/tn/esprit/energyshare/marketplace/exception/GlobalExceptionHandler.java) traduit les conflits MongoDB de codes 112 et 11000 en `409`. En cas de conflit, relire la demande et relancer le matching avant toute nouvelle réservation. Les transactions MongoDB nécessitent un replica set ou un déploiement équivalent. L’appel synchrone à Monitoring se produit pendant la transaction de publication et peut allonger sa durée. Monitoring ne participe pas au rollback MongoDB.

## 5. Démonstration dans Swagger ou Postman

Utiliser un environnement isolé avec MongoDB transactionnel, Marketplace, Monitoring, Eureka et la Gateway. Choisir des foyers sans autre offre sur le créneau. Remplacer les dates si elles sont passées. Utiliser `Content-Type: application/json`.

**A. Publier les offres.** Envoyer `POST /api/offers` pour A puis reprendre ce modèle avec les deux autres vendeurs du tableau de la section 1. Conserver les identifiants renvoyés.

```json
{
  "sellerHouseholdId": "H001",
  "quantityKwh": 1,
  "pricePerKwh": 0.200,
  "zone": "Ariana",
  "startTime": "2027-06-15T14:00:00",
  "endTime": "2027-06-15T18:00:00"
}
```

**B. Créer le besoin.** Envoyer `POST /api/requests`.

```json
{
  "buyerHouseholdId": "H002",
  "requestedKwh": 4,
  "maxPrice": 0.350,
  "zone": "Ariana",
  "startTime": "2027-06-15T14:00:00",
  "endTime": "2027-06-15T18:00:00"
}
```

**C. Obtenir les suggestions.** Appeler `GET /api/matching/requests/{requestId}/offers` avec le nouvel identifiant. Sur ces seules données, vérifier l’ordre A, B, C et le total de 1,050 TND.

**D. Réserver A.** Envoyer `POST /api/reservations` avec les identifiants réels.

```json
{
  "offerId": "ID_OFFRE_A",
  "requestId": "ID_DEMANDE",
  "buyerHouseholdId": "H002",
  "reservedKwh": 1
}
```

Relancer le matching avant expiration. Le besoin restant vaut 3 kWh, le total estimé pour B et C vaut 0,850 TND. La première réservation n’est pas facturée deux fois dans l’estimation. Si toutes les quantités sont réservées, la demande devient `FULFILLED` et le matching renvoie `409`.

| HTTP | Diagnostic |
| --- | --- |
| `200` | Proposition complète, partielle ou vide pour une demande éligible |
| `400` | Données de publication ou de réservation invalides, achat de sa propre offre ou foyer incompatible avec la demande |
| `404` | Identifiant de demande ou d’offre introuvable |
| `409` | Besoin déjà couvert ou échu, surplus dépassé, offre incompatible, quantité insuffisante ou conflit concurrent |
| `422`, `502`, `503` | Données absentes ou problème d’appel à Monitoring lors d’une publication. Consulter le guide des offres |

## 6. Tests reproductibles et limites

[MarketplaceRulesIT](src/test/java/tn/esprit/energyshare/marketplace/MarketplaceRulesIT.java) utilise un replica set MongoDB local et un client Monitoring simulé à 5 kWh. Les tests partagent la [configuration MongoDB isolée](src/test/java/tn/esprit/energyshare/marketplace/MarketplaceMongoTest.java) avec ceux de l’expiration. Les tests concurrents lancent deux contextes Spring et deux clients MongoDB, dans une même JVM.

Pour les rejouer, utiliser le bloc Docker PowerShell de la [section 5 du guide d’expiration](Expiration-Automatique.md#5-tests-reproductibles). Remplacer la commande Maven dans le bloc `try` par celle-ci, avant l’arrêt du conteneur.

```powershell
.\mvnw.cmd "-Dtest=MarketplaceRulesIT,MarketplaceExpirationIT,EnergyReservationLifecycleTest,MarketplaceModelTest,EnergyOfferCrudTest,EnergyRequestCrudTest" test
```

Sans la variable `EXPIRATION_TEST_PORT` du bloc Docker, les tests d’intégration sont ignorés. Vérifier que `Skipped` vaut zéro.

| Scénario vérifié sur MongoDB 7 | Résultat attendu |
| --- | --- |
| Modification, chevauchement, annulation, créneau adjacent et vendeur différent | Seuls les volumes concernés sont comptés |
| Réservation puis confirmation totale | Le vendeur ne peut pas republier le même surplus |
| Offres incompatibles, couverture partielle puis complète, prix modifié après suggestion | Sélection conforme et refus d’une réservation devenue incompatible |
| Prix identiques et réservation déjà existante | Ordre stable par identifiant et estimation du seul besoin restant |
| Réservations de 0,1 et 0,2 kWh puis annulations | Stock initial de 0,3 kWh intégralement restitué |
| Deux acheteurs demandant 4 kWh sur 5 | Une seule réservation, 1 kWh disponible et 4 kWh réservés au total sur les demandes |
| Deux publications simultanées de 3 kWh avec 1 kWh déjà publié | Une seule publication supplémentaire et 4 kWh au total |

**Bilan de l’étape 1.7** — 46 tests ciblés réussis, dont 7 tests d’intégration des règles métier, 3 de l’expiration et 36 tests des offres, demandes, réservations et du modèle. Le test HTTP de conflit utilise une exception simulée. La chaîne complète Gateway, Eureka, OpenFeign et Monitoring reste à valider à l’étape 1.8. Keycloak devra encore vérifier la propriété des foyers.
