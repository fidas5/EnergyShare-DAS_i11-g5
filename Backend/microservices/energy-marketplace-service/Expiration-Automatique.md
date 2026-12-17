# EnergyShare · Expiration automatique avec Spring et MongoDB

**Marketplace · Étape 1.6 · Guide technique et scénario de soutenance**

À l’échéance d’une [réservation](CRUD-EnergyReservation.md), Marketplace libère les kWh bloqués, même si l’acheteur ferme son navigateur. Il archive aussi les [offres](CRUD-EnergyOffer.md) et les [demandes](CRUD-EnergyRequest.md) échues en conservant leur historique. Aucun appel du frontend n’est nécessaire.

## 1. Quelles données changent ?

Le traitement prend une date de référence au début du passage. Les dates égales à cette limite sont incluses. Les documents qui arrivent à échéance plus tard attendent le prochain passage.

| Collection | Statuts visés | Condition de date | Effet |
| --- | --- | --- | --- |
| `energy_offers` | `ACTIVE` | `endTime` atteint | Passage à `EXPIRED` et actualisation de `updatedAt` |
| `energy_requests` | `OPEN`, `PARTIALLY_FULFILLED` | `endTime` atteint | Passage à `EXPIRED` et actualisation de `updatedAt` |
| `energy_reservations` | `PENDING` | `expiresAt` atteint | Passage à `EXPIRED`, écriture de `resolvedAt` et restitution des kWh |

Les offres `COMPLETED`, les demandes `FULFILLED` et les documents annulés restent hors des mises à jour groupées. Une réservation `CONFIRMED` ne restitue jamais son volume au passage de son ancienne échéance.

**Cas particulier d’une demande entièrement couverte.** Si elle passe sa date de fin en étant `FULFILLED`, le traitement groupé la conserve. Si une réservation en attente expire ensuite, la restitution recalcule la demande et la passe à `EXPIRED` lorsque sa période est terminée. Elle ne réapparaît donc pas sur le marché.

**Pourquoi deux dates ?** `expiresAt` indique quand le droit de confirmer s’arrête. `resolvedAt` indique quand le traitement a effectivement enregistré la transition. Entre les deux, la confirmation et la lecture pour Transaction sont déjà bloquées, même si le document affiche encore `PENDING`.

## 2. Configuration

L’annotation `@EnableScheduling` active le planificateur dans [l’application Spring Boot](src/main/java/tn/esprit/energyshare/marketplace/EnergyMarketplaceServiceApplication.java). Les réglages sont dans [application.properties](src/main/resources/application.properties). La durée des nouvelles réservations a une valeur par défaut dans le service.

| Propriété Spring | Défaut | Signification |
| --- | --- | --- |
| `marketplace.expiration.enabled` | `true` | Active la tâche sur cette instance |
| `marketplace.expiration.delay-ms` | `30000` | Attente de 30 secondes après la fin de chaque passage local |
| `marketplace.expiration.lease-ms` | `120000` | Validité maximale du verrou partagé, 2 minutes par défaut |
| `marketplace.reservation.ttl-minutes` | `30` | Durée maximale d’une nouvelle réservation, limitée par les dates de fin de l’offre et de la demande |

Les durées doivent être positives. Changer le délai du planificateur ne change pas les échéances déjà enregistrées. Pour désactiver l’automatisation sur tout le service, régler `enabled=false` sur **toutes** les instances. La route manuelle reste disponible.

```java
@Scheduled(fixedDelayString = "${marketplace.expiration.delay-ms:30000}")
public void run() {
    // Acquisition du verrou puis traitement des documents échus
}
```

Avec `fixedDelay`, une tâche locale qui prend 4 secondes et démarre à 14 h 00 min 00 s peut reprendre vers 14 h 00 min 34 s. Chaque instance suit son propre rythme. Deux passages peuvent se succéder rapidement si les instances démarrent à des instants différents. Le délai configuré ne garantit pas une restitution à la seconde exacte.

## 3. Comment deux instances se coordonnent

Eureka découvre les instances et la Gateway distribue les requêtes HTTP. Chaque JVM déclenche toutefois sa propre tâche Spring. Le [planificateur Marketplace](src/main/java/tn/esprit/energyshare/marketplace/service/MarketplaceExpirationJob.java) coordonne ces déclenchements grâce à la base MongoDB commune.

```mermaid
sequenceDiagram
    participant A as Instance A
    participant DB as MongoDB partagé
    participant B as Instance B
    A->>DB: Acquérir le verrou expiration avec le jeton A
    DB-->>A: Verrou accordé
    B->>DB: Demander le même verrou
    DB-->>B: Identifiant déjà occupé
    Note over B: Fin de ce passage
    A->>DB: Expirer offres et demandes éligibles
    A->>DB: Résoudre chaque réservation dans sa transaction
    A->>DB: Libérer uniquement le verrou portant le jeton A
```

### Première protection · Verrou partagé à durée limitée

La collection `marketplace_locks` contient au plus un document de clé `_id = expiration`. Il porte un `token` UUID propre au passage et une date `until`. Ce document est généralement absent entre deux passages.

1. `findAndModify` avec `upsert` tente d’insérer la clé ou de reprendre un verrou arrivé à échéance.
2. Si l’autre instance détient encore le verrou, l’unicité native de `_id` empêche une deuxième insertion. Le traitement intercepte `DuplicateKeyException` et termine le passage local.
3. En fin de passage, le bloc `finally` supprime le document uniquement si le jeton correspond. Un ancien propriétaire ne peut pas supprimer le verrou de son successeur.
4. Si le processus s’arrête brutalement, une autre instance peut reprendre après `until`. Le délai est une borne de validité du verrou, pas un délai avant chaque exécution normale.

### Deuxième protection · Écritures conditionnelles et transactions

Le verrou ne se renouvelle pas automatiquement. La tâche vérifie le temps restant avant chaque phase et entre les réservations. Une opération déjà lancée peut finir après l’échéance du verrou. Les écritures restent donc protégées même en cas de chevauchement ou d’appel manuel concurrent.

- Les deux `updateMulti` filtrent les statuts et les dates au moment de l’écriture. Un document déjà expiré ne correspond plus.
- Les identifiants des réservations échues sont lus par curseur, avec des lots de 100. Cette taille ne limite pas le passage à 100 réservations.
- Chaque appel à [expireReservation](src/main/java/tn/esprit/energyshare/marketplace/service/EnergyReservationService.java) traverse un autre composant Spring pour appliquer `@Transactional`. La mise à jour exige que la réservation soit encore `PENDING` avec la même échéance. Une répétition après expiration ne déplace plus de kWh.
- La réservation, le compteur de l’offre et celui de la demande liée sont modifiés dans **une transaction par réservation**. Une erreur provoque le rollback de cette transaction. Les autres dossiers continuent et les réservations encore en attente seront réexaminées.
- Les deux traitements groupés et les différentes restitutions ne forment pas une transaction globale. MongoDB peut signaler un conflit d’écriture concurrente. Un passage ultérieur reprend les documents encore éligibles.

Ce mécanisme vise une seule restitution par réservation. Il ne garantit pas un seul déclenchement de la tâche sur l’ensemble du cluster.

## 4. Démonstration locale avec deux instances

Utiliser une base de test MongoDB compatible avec les transactions multi-documents, par exemple un replica set. Les deux processus doivent partager le même `MONGODB_URI`, la même base `energyshare_marketplace`, le même fuseau horaire et des horloges synchronisées. Préparer Eureka et la Gateway si la démonstration utilise le port 8090. Monitoring est nécessaire pour publier une offre.

Depuis le dossier du guide, ouvrir deux terminaux PowerShell. Construire une seule fois le projet avec Java 17.

```powershell
.\mvnw.cmd -DskipTests package
```

Dans le premier terminal, lancer le JAR avec une réservation valable une minute au maximum et une attente de cinq secondes entre les passages.

```powershell
java -jar target/energy-marketplace-service-0.0.1-SNAPSHOT.jar --server.port=8083 --marketplace.reservation.ttl-minutes=1 --marketplace.expiration.delay-ms=5000
```

Dans le deuxième terminal, utiliser un autre port libre.

```powershell
java -jar target/energy-marketplace-service-0.0.1-SNAPSHOT.jar --server.port=8084 --marketplace.reservation.ttl-minutes=1 --marketplace.expiration.delay-ms=5000
```

### Démontrer une seule restitution

Préparer une offre de 10 kWh et une demande de 4 kWh dans la même zone, avec deux foyers distincts et des périodes compatibles restant valides plusieurs minutes. Utiliser les vrais identifiants. Envoyer une seule fois `POST /api/reservations` avec `Content-Type: application/json`.

```json
{
  "offerId": "ID_OFFRE",
  "requestId": "ID_DEMANDE",
  "buyerHouseholdId": "H002",
  "reservedKwh": 4
}
```

Noter `id` et `expiresAt`. Sans appeler `PATCH`, lire les trois documents avant et après l’échéance sur les deux ports.

```http
GET /api/reservations/{id}
GET /api/offers/{offerId}
GET /api/requests/{requestId}
```

| Moment | Réservation | Disponible sur l’offre | Cumul de la demande | Statut de la demande |
| --- | --- | ---: | ---: | --- |
| Après création | `PENDING` | 6 kWh | 4 kWh | `FULFILLED` |
| Après expiration traitée | `EXPIRED` | 10 kWh | 0 kWh | `OPEN` |
| Après plusieurs passages supplémentaires | `EXPIRED` | 10 kWh | 0 kWh | `OPEN` |

Rejouer `PATCH /api/reservations/{id}/expire` après le traitement doit conserver 10 kWh disponibles. Pour démontrer les deux autres expirations, publier séparément une offre et une demande sans réservation dont les périodes se terminent bientôt. Après le prochain passage réussi, vérifier `EXPIRED` dans leur historique et leur absence des listes `/available`.

## 5. Tests reproductibles

[MarketplaceExpirationIT](src/test/java/tn/esprit/energyshare/marketplace/MarketplaceExpirationIT.java) utilise une base aléatoire par test sur un replica set local jetable. Le test ignore l’URI habituelle de Marketplace. Il requiert `EXPIRATION_TEST_PORT` et doit être explicitement sélectionné avec Maven.

| Test d’intégration | Vérification |
| --- | --- |
| Déclenchement Spring réel | Une réservation arrive à échéance après le démarrage du contexte. Le minuteur la traite sans appel manuel |
| Deux contextes Spring, deux clients MongoDB | La première instance est suspendue après acquisition. La seconde ne peut pas traiter la réservation. Après reprise puis nouveau passage, 4 kWh sont restitués une seule fois |
| Reprise et isolation des erreurs | Un verrou abandonné est repris. Une demande manquante provoque un rollback, tandis que les autres documents éligibles expirent et les états définitifs sont préservés |

Exemple PowerShell avec Docker, depuis ce dossier. Le port local 27027 doit être libre. Le conteneur temporaire utilise un volume anonyme et disparaît à l’arrêt.

```powershell
$container = docker run --rm -d -p 127.0.0.1:27027:27017 mongo:7.0 --replSet rs0 --bind_ip_all
if ($LASTEXITCODE -ne 0) { throw "Impossible de démarrer MongoDB" }
try {
    Start-Sleep -Seconds 3
    docker exec $container mongosh --quiet --eval 'rs.initiate({_id:"rs0",members:[{_id:0,host:"localhost:27017"}]}); for(let i=0;i<40 && !db.hello().isWritablePrimary;i++) sleep(250); if(!db.hello().isWritablePrimary) quit(1)'
    if ($LASTEXITCODE -ne 0) { throw "Replica set indisponible" }
    $env:EXPIRATION_TEST_PORT = "27027"
    .\mvnw.cmd "-Dtest=MarketplaceExpirationIT,EnergyReservationLifecycleTest,MarketplaceModelTest,EnergyOfferCrudTest,EnergyRequestCrudTest" test
    if ($LASTEXITCODE -ne 0) { throw "Échec des tests" }
} finally {
    Remove-Item Env:EXPIRATION_TEST_PORT -ErrorAction SilentlyContinue
    docker stop $container
}
```

Résultat vérifié à l’étape 1.6 sur MongoDB 7.0 avec un port local attribué par Docker — **38 tests réussis** dont trois tests d’intégration et les 35 tests existants. L’avertissement `Could not expire reservation` est attendu dans le scénario qui provoque volontairement un rollback. Le test de concurrence utilise deux contextes Spring dans une même JVM. Le lancement de deux applications complètes derrière Eureka reste une vérification distincte.

## 6. Diagnostic

| Symptôme | Vérification |
| --- | --- |
| Une réservation échue reste `PENDING` | Vérifier l’heure de la JVM, `enabled`, les journaux de la tâche, les documents liés et la prise en charge des transactions par MongoDB |
| Un verrou est visible après un arrêt brutal | Consulter `until` et attendre la reprise. Ne pas retirer manuellement un verrou actif |
| Les balayages deviennent longs | Mesurer la durée, adapter le bail et envisager des index composés sur `status, expiresAt` et `status, endTime` |
| Une réservation échoue à chaque passage | Identifier son `id` dans les journaux et corriger les références ou compteurs incohérents. Les autres réservations restent traitées |

La coordination repose sur MongoDB. Cette étape ne configure ni les échanges RabbitMQ ni les autorisations Keycloak.
