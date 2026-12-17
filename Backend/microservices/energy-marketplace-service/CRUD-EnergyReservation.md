# EnergyShare · Cycle de vie des réservations

**Marketplace · Étape 1.5 · Guide technique et scénario de soutenance**

Une réservation bloque temporairement une quantité d’énergie sur une [offre](CRUD-EnergyOffer.md). Elle peut aussi couvrir une partie d’une [demande](CRUD-EnergyRequest.md). Le vendeur et le prix sont copiés depuis l’offre au moment de la réservation.

**Point clé pour la soutenance** — Les kWh sont déduits à la création. La confirmation enregistre la vente simulée sans déduire le volume une deuxième fois. Seules l’annulation et l’expiration restituent l’énergie.

## 1. États et échéance

```mermaid
stateDiagram-v2
    [*] --> PENDING : Création
    PENDING --> CONFIRMED : Confirmation avant échéance
    PENDING --> CANCELLED : Annulation avant échéance
    PENDING --> EXPIRED : Traitement à partir de l’échéance
    CONFIRMED --> [*]
    CANCELLED --> [*]
    EXPIRED --> [*]
```

Pour une nouvelle réservation, `expiresAt` est la première de ces trois dates.

- L’instant de création plus la durée configurée, 30 minutes par défaut.
- La fin de disponibilité de l’offre.
- La fin de la demande si la réservation est liée à une demande.

Exemple pour une création à 14 h 00 avec une offre valable jusqu’à 15 h et une demande se terminant à 14 h 12. La réservation expire à 14 h 12. Dès cette heure, la confirmation et l’annulation sont refusées.

**Depuis l’étape 1.6**, [le traitement planifié](Expiration-Automatique.md) restitue automatiquement les kWh. Entre l’échéance et le prochain passage réussi, une réservation peut encore apparaître `PENDING` mais la lecture destinée à Transaction la refuse déjà. La route manuelle reste disponible.

| Opération | Réservation | Offre | Demande liée |
| --- | --- | --- | --- |
| Créer pour Q kWh | `PENDING` | `remainingKwh` diminue de Q | `reservedKwh` augmente de Q |
| Confirmer | `CONFIRMED` | `confirmedKwh` augmente de Q, disponible inchangé | Cumul inchangé |
| Annuler | `CANCELLED` | Q redevient disponible dans le compteur | Q est retiré du cumul |
| Expirer | `EXPIRED` | Même restitution que pour une annulation | Même recalcul, sans rouvrir une demande échue |

Une offre de 10 kWh entièrement réservée reste `ACTIVE` avec 0 kWh disponibles tant que des réservations sont en attente. Elle passe à `COMPLETED` quand tout le volume est confirmé, qu’il ne reste plus d’énergie disponible et qu’aucune réservation n’est en attente. Le contrôle des quantités tolère un écart de `0.000001` kWh.

Une demande est `FULFILLED` quand tout son besoin est réservé, même avant confirmation. Après restitution, elle redevient `OPEN` si le cumul est nul ou `PARTIALLY_FULFILLED` si une partie reste couverte. Une demande annulée ou expirée conserve son état terminal. La restitution ne prolonge aucune période de disponibilité.

## 2. Contrat HTTP

Utiliser [la Gateway](http://localhost:8090) ou [Marketplace directement](http://localhost:8083). Les chemins ci-dessous sont relatifs à **`/api/reservations`**. [Swagger UI](http://localhost:8090/swagger-ui.html) permet d’explorer les routes exposées par le profil actif.

| Méthode | Suffixe | Succès et utilisation |
| --- | --- | --- |
| `POST` | Aucun | `201` avec la réservation créée |
| `GET` | Aucun | `200` avec tout l’historique |
| `GET` | `/{id}` | `200` avec le détail, même après résolution |
| `GET` | `/household/{householdId}` | `200` avec les achats du foyer |
| `GET` | `/seller/{householdId}` | `200` avec les réservations reçues par le vendeur |
| `GET` | `/offer/{offerId}` | `200` avec les réservations d’une offre |
| `GET` | `/request/{requestId}` | `200` avec les réservations liées à une demande |
| `GET` | `/{id}/transaction` | `200` avec les données utiles à une nouvelle transaction si la réservation est encore éligible |
| `DELETE` | `/{id}` | `204` sans corps, annulation logique |
| `PATCH` | `/{id}/expire` | `200` avec la réservation expirée, uniquement à partir de l’échéance |
| `PATCH` | `/{id}/confirm` | `200` avec la réservation confirmée. Route enregistrée uniquement sous le profil Spring `demo` |

Les listes sans résultat renvoient `[]`. Les commandes `PATCH` et `DELETE` n’ont pas de corps. Un appel répété vers le **même état final** réussit sans déplacer les kWh une nouvelle fois. Une transition vers un état final différent renvoie `409`. Deux `POST` identiques peuvent créer deux réservations si le volume le permet. Éviter de relancer une création sans vérifier l’historique.

Le prix, l’acheteur et le volume ne sont pas éditables après création. Pour changer de quantité, annuler la réservation encore valide, vérifier le stock puis en créer une nouvelle.

## 3. Démonstration dans Postman ou Swagger

Depuis l’étape 1.7, les [règles métier du matching](Regles-Metier-Matching.md) sont revérifiées lors de la réservation. Avec les 5 kWh simulés par Monitoring, adapter le scénario de 10 kWh à une offre de 5 kWh. Après réservation de 4 kWh, il restera alors 1 kWh.

### Préparer le service

Utiliser Java 17, une configuration MongoDB permettant les transactions multi-documents (par exemple un replica set) et les variables habituelles du service, dont `MONGODB_URI`. Préparer une offre active de 10 kWh à 0,300 TND/kWh du foyer H001 et un foyer acheteur H002. La publication de l’offre requiert Monitoring. Utiliser les vrais identifiants MongoDB à la place des valeurs fictives.

Pour raccourcir la démonstration d’expiration, lancer Marketplace depuis ce dossier en PowerShell sur une base de test.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo" "-Dspring-boot.run.arguments=--marketplace.reservation.ttl-minutes=1"
```

Le paramètre `marketplace.reservation.ttl-minutes` doit être un entier positif. Retirer le deuxième argument `-D` pour revenir à 30 minutes. Le changement concerne les nouvelles réservations. Le profil `demo` autorise la confirmation manuelle sans justificatif de paiement. Le réserver à une démonstration locale isolée.

### A. Réserver et annuler sans demande

Envoyer `POST /api/reservations` avec `Content-Type: application/json`.

```json
{
  "offerId": "ID_OFFRE",
  "buyerHouseholdId": "H002",
  "reservedKwh": 4
}
```

1. Vérifier `201`, `PENDING`, `expiresAt` et le prix copié. Noter l’identifiant retourné.
2. Lire `GET /api/offers/ID_OFFRE`. Il reste 6 kWh.
3. Avant l’échéance, envoyer deux fois `DELETE /api/reservations/{id}`.
4. Vérifier `204` aux deux appels. Le stock final vaut 10 kWh et l’historique conserve la réservation `CANCELLED`.

### B. Réserver via le matching et confirmer

Créer une demande de 4 kWh de H002, de même zone, avec un prix plafond suffisant et une période incluse dans l’offre. Vérifier `GET /api/matching/requests/{requestId}/offers` puis envoyer `POST /api/reservations`.

```json
{
  "offerId": "ID_OFFRE",
  "requestId": "ID_DEMANDE",
  "buyerHouseholdId": "H002",
  "reservedKwh": 4
}
```

1. Vérifier que la demande est `FULFILLED` et que l’offre contient 6 kWh disponibles.
2. Lire `GET /api/reservations/{id}/transaction` avant la confirmation.
3. Sous le profil `demo`, envoyer `PATCH /api/reservations/{id}/confirm` avant l’échéance.
4. Vérifier `CONFIRMED`, `resolvedAt`, `remainingKwh = 6` et `confirmedKwh = 4`. Une deuxième confirmation laisse ces chiffres inchangés. L’annulation renvoie maintenant `409`.
5. Pour montrer la clôture, réserver directement les 6 kWh restants, puis confirmer cette nouvelle réservation. L’offre affiche `COMPLETED`, 0 kWh disponibles et 10 kWh confirmés.

### C. Tester l’expiration

Utiliser une autre offre disponible et créer une réservation distincte. Appeler `PATCH /api/reservations/{id}/expire` avant l’échéance pour observer `409`. Attendre `expiresAt` et répéter l’appel. Vérifier `EXPIRED`, `resolvedAt` et la restitution des kWh. Une deuxième expiration conserve le même résultat.

## 4. Données et règles de cohérence

La collection MongoDB `energy_reservations` conserve les champs de [EnergyReservation](src/main/java/tn/esprit/energyshare/marketplace/entity/EnergyReservation.java).

| Champ | Type Java | Règle |
| --- | --- | --- |
| `id` | `String` | Identifiant de la réservation |
| `offerId` | `String` | Offre obligatoire, active, non échue et suffisamment approvisionnée |
| `requestId` | `String` | Facultatif, omis ou vide pour une réservation directe |
| `buyerHouseholdId` | `String` | Acheteur obligatoire, différent du vendeur. Doit correspondre au foyer de la demande liée |
| `sellerHouseholdId` | `String` | Vendeur copié depuis l’offre |
| `pricePerKwh` | `BigDecimal` | Prix unitaire accepté à la création, stocké en `Decimal128` |
| `reservedKwh` | `Double` | Quantité finie et positive, limitée par l’offre et le besoin restant |
| `createdAt`, `expiresAt`, `resolvedAt` | `LocalDateTime` | Création, limite de validité et instant du traitement final. `resolvedAt` reste nul en attente |
| `status` | `ReservationStatus` | État actuel de la réservation |

Les dates utilisent l’heure locale de la JVM. `resolvedAt` peut être postérieur à `expiresAt` si le traitement de l’expiration est retardé.

**Contrôles métier.** Une demande liée doit être `OPEN` ou `PARTIALLY_FULFILLED`, encore valide et située dans la même zone. Le prix de l’offre doit respecter son plafond et son créneau doit couvrir toute la période demandée. Une offre du foyer acheteur est refusée.

**Écritures.** Les méthodes publiques de création et de résolution utilisent `@Transactional` avec [MongoTransactionConfig](src/main/java/tn/esprit/energyshare/marketplace/config/MongoTransactionConfig.java). La création décrémente l’offre sous condition de disponibilité. La résolution vérifie l’identifiant, le statut `PENDING` et l’échéance lue avant d’écrire. Si une écriture liée échoue, l’exception doit provoquer l’annulation de toute la transaction MongoDB. Une confirmation écrit le cumul `confirmedKwh` sur l’offre commune pour que les confirmations concurrentes ne l’ignorent pas.

Cette transaction est locale à Marketplace. Elle n’englobe pas la base SQL de Transaction. Les conflits réels entre écritures MongoDB, la stratégie de nouvelle tentative et le rollback restent à tester sur un replica set.

## 5. Contrat proposé au microservice Transaction

Exemple simplifié de réponse à `GET /api/reservations/{id}/transaction` avant l’échéance.

```json
{
  "id": "ID_RESERVATION",
  "buyerHouseholdId": "H002",
  "sellerHouseholdId": "H001",
  "energyKwh": 4.0,
  "pricePerKwh": 0.300,
  "status": "PENDING",
  "expiresAt": "2027-06-15T14:30:00"
}
```

La réponse dédiée expose `reservedKwh` sous le nom `energyKwh`. Transaction pourra calculer le montant en multipliant cette quantité par le prix unitaire. La lecture ne confirme rien et ne prolonge aucun délai.

| Point | Marketplace | Coordination avec Transaction |
| --- | --- | --- |
| Route | `/{id}/transaction` sous `/api/reservations` | Le client actuel lit encore `/{id}` |
| Identifiants | Chaînes | Adapter les `Long` attendus, y compris pour les événements RabbitMQ |
| État initial | `PENDING` | Le client vérifie encore `RESERVED` |
| Identités | Deux identifiants de foyer | Résoudre `buyerId` et `sellerId` via le modèle utilisateur convenu. Un foyer et un utilisateur ont des identifiants distincts |
| Confirmation et annulation | Méthodes métier existantes | Brancher ultérieurement `transaction.confirmed` et `transaction.cancelled` et convenir du traitement des événements tardifs |

**L’intégration de bout en bout reste à faire.** Le service Transaction n’a pas été modifié. La route `demo` simule une confirmation. Aucun paiement ni message RabbitMQ n’est produit par cette route.

## 6. Diagnostic et fichiers utiles

| HTTP | Cause à vérifier |
| --- | --- |
| `400` | Quantité invalide, identifiant obligatoire vide, achat de sa propre offre ou demande d’un autre foyer |
| `404` | Réservation, offre ou demande introuvable. Pour la confirmation manuelle, vérifier le profil actif |
| `409` | Énergie insuffisante, incompatibilité avec la demande, délai dépassé, expiration prématurée, état incompatible ou données de prix et vendeur manquantes pour Transaction |

| Fichier | Rôle |
| --- | --- |
| [EnergyReservationController](src/main/java/tn/esprit/energyshare/marketplace/controller/EnergyReservationController.java) | Création, lectures, annulation et expiration |
| [ReservationDemoController](src/main/java/tn/esprit/energyshare/marketplace/controller/ReservationDemoController.java) | Confirmation locale sous le profil `demo` |
| [EnergyReservationService](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyReservationService.java) | Validation, transitions, clôture et restitution |
| [EnergyReservationRepository](src/main/java/tn/esprit/energyshare/marketplace/repository/EnergyReservationRepository.java) | Recherche par acheteur, vendeur, offre et demande |
| [CreateReservationRequest](src/main/java/tn/esprit/energyshare/marketplace/dto/CreateReservationRequest.java) et [ReservationTransactionDTO](src/main/java/tn/esprit/energyshare/marketplace/dto/ReservationTransactionDTO.java) | Corps de création et contrat de lecture pour Transaction |
| [EnergyOffer](src/main/java/tn/esprit/energyshare/marketplace/entity/EnergyOffer.java) | Quantités proposées, disponibles et confirmées |

## 7. Tests et limites

Depuis ce dossier dans PowerShell, relancer les quatre suites ciblées.

```powershell
.\mvnw.cmd "-Dtest=EnergyReservationLifecycleTest,EnergyRequestCrudTest,EnergyOfferCrudTest,MarketplaceModelTest" test
```

À l’étape 1.5, le bilan est de **35 tests réussis**, dont [14 tests de réservation](src/test/java/tn/esprit/energyshare/marketplace/EnergyReservationLifecycleTest.java), 12 de demandes, 7 d’offres et 2 du modèle. Les tests utilisent MockMvc et Mockito avec une persistance simulée.

- [ ] Vérifier en base les trois parcours et deux confirmations concurrentes sur la même offre.
- [ ] Vérifier que le stock et la demande restent inchangés après une erreur au milieu d’une transaction.
- [ ] Examiner les anciens documents. Les compteurs confirmés, données de vendeur et de prix, échéances et dates de résolution antérieures ne sont pas recalculés.
- [x] Automatiser le traitement des réservations échues à l’étape 1.6.
- [ ] Protéger les lectures et actions avec Keycloak. Les identifiants de foyer transmis par le client ne prouvent pas son identité.
- [ ] Harmoniser le contrat avec Transaction et tester les événements répétés ou tardifs.
