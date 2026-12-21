# EnergyShare · Intégration globale de Marketplace

**Étape 1.8 · Tests HTTP avec Postman, Newman et Docker Compose**

[Collection Postman v2.1](integration/Marketplace.postman_collection.json) · [Pile de test](integration/compose.yaml) · [Résultats des vérifications](integration/resultats.json)

Le parcours utilise les JAR des quatre modules du dépôt. Il vérifie la découverte Eureka, le routage de la Gateway, deux processus Marketplace, les appels OpenFeign à Monitoring, les écritures MongoDB et la reprise après une panne de Monitoring.

```mermaid
flowchart LR
    P[Postman ou Newman] --> G[Gateway 18090]
    G --> A[Marketplace A 18083]
    G --> B[Marketplace B 18084]
    G -. registre .-> E[Eureka 18761]
    A -. découverte .-> E
    B -. découverte .-> E
    A --> DB[(MongoDB rs0)]
    B --> DB
    A -->|Feign| M[Monitoring 18082]
    B -->|Feign| M
    M --> SQL[(PostgreSQL)]
```

Les numéros du diagramme sont les ports exposés sur la machine. Docker utilise les ports internes 8090, 8083, 8084, 8761 et 8082. Les deux bases sont accessibles uniquement dans le réseau Compose du test. Elles utilisent `tmpfs` et perdent leurs données à l’arrêt. **Conserver la pile habituelle et ses données séparées de ce test.**

## 1. Préparer la pile isolée

Prévoir Docker Desktop en mode Linux, Java 17 pour Maven, PowerShell et Postman ou Node.js pour Newman. Prévoir les ports locaux 18082, 18083, 18084, 18090 et 18761 libres. La pile démarre Marketplace avec le profil `demo` et une durée maximale de réservation de 1 minute. La planification attend 2 secondes entre deux passages locaux. Ces paramètres concernent uniquement la démonstration.

Dans PowerShell, depuis le dossier `Backend/microservices/energy-marketplace-service` contenant ce guide, construire les quatre applications.

```powershell
$runner = (Resolve-Path .\mvnw.cmd).Path
foreach ($module in @('.', '../energy-monitoring-service', '../../api-gateway', '../../eureka-server/eureka-server')) {
    Push-Location $module
    try {
        & $runner -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw "Échec de compilation de $module" }
    } finally {
        Pop-Location
    }
}
Set-Location integration
docker compose -p energyshare-marketplace-it up -d
docker compose -p energyshare-marketplace-it ps -a
```

Le fichier Compose monte les JAR en lecture seule sous `/it.jar`. Par défaut, il utilise `eclipse-temurin:25-jre`, comme les Dockerfiles des services. Lors du test sur ce poste, la variable `$env:MARKETPLACE_IT_JRE = 'energyshare-energy-marketplace-service:latest'` a permis de réutiliser le runtime Java déjà installé dans cette image locale, avec le point d’entrée et le JAR remplacés pour chaque processus. Pour reproduire exactement ce choix, définir la variable avant `docker compose up`. Le conteneur d’initialisation `mongo-init` doit sortir avec le code 0.

Attendre l’inscription des deux instances dans [Eureka](http://127.0.0.1:18761) puis vérifier plusieurs fois [la route de diagnostic](http://127.0.0.1:18090/api/offers/instance). La Gateway doit joindre les deux ports internes. La [description OpenAPI](http://127.0.0.1:18090/marketplace/v3/api-docs) décrit les routes. Pour les tests métier, utiliser l’URL de la Gateway plutôt qu’une adresse interne Docker.

## 2. Lancer la collection

1. Dans Postman, importer `Marketplace.postman_collection.json` depuis le dossier `integration`.
2. Choisir le Collection Runner, une itération, sans environnement qui redéfinit les variables. Utiliser l’application de bureau ou un agent local capable d’atteindre les ports de boucle locale.
3. Exécuter les dossiers 01 à 06 ensemble dans l’ordre. Le premier appel crée les identifiants des foyers, une zone unique et des dates futures. Les réponses alimentent les variables d’offre, de demande et de réservation. Un nouveau passage crée un nouveau jeu de données.
4. Laisser le Runner interroger le détail toutes les quatre secondes. La lecture est répétée jusqu’au passage à `EXPIRED` ou jusqu’à la limite du scénario. Ce mécanisme requiert le Runner et ne s’applique pas à un simple clic sur Send.
5. Pour la panne et la reprise, suivre la section 3. Ces deux dossiers sont ignorés par défaut.

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `baseUrl` | `http://127.0.0.1:18090` | Gateway des routes métier |
| `eurekaUrl` | `http://127.0.0.1:18761` | Registre |
| `monitoringUrl` | `http://127.0.0.1:18082` | Appel direct de contrôle du surplus |
| `marketA`, `marketB` | `http://127.0.0.1:18083`, `http://127.0.0.1:18084` | Lecture croisée d’une même réservation |
| `testConfirmation` | `true` | Exécuter les commandes du profil de démonstration |
| `testExpiration` | `true` | Tester le vrai minuteur. Utiliser les paramètres de durée du Compose et des JVM en UTC |
| `testOutage` | `false` | Activer uniquement le dossier de panne ou celui de reprise, séparément |

Variante Newman depuis `integration`, sans installation globale. Le dossier `target` est ignoré par Git.

```powershell
npm.cmd install --prefix ../target/postman-runner --no-fund --no-audit --ignore-scripts newman@6.2.3
$newman = "../target/postman-runner/node_modules/newman/bin/newman.js"
node $newman run Marketplace.postman_collection.json --timeout-request 15000 --timeout-script 12000 --bail failure
```

Les requêtes de démonstration modifient les données. Ne pas diriger cette collection vers un environnement de production. Utiliser le réseau de test sans autre activité pour que les assertions sur la répartition de charge restent reproductibles.

## 3. Panne et reprise de Monitoring

Les dossiers 07 et 08 sont séparés pour que l’arrêt soit volontaire et que la disponibilité de Monitoring puisse être contrôlée. Avec Postman, définir `testOutage` à `true` et exécuter le dossier 07 seul pendant la panne. Après redémarrage, exécuter le dossier 08 seul et remettre `testOutage` à `false`. Chacun génère son propre foyer.

Pour Newman, depuis `integration` et après définition de `$newman` comme ci-dessus, ces commandes ne ciblent que le projet temporaire.

```powershell
docker compose -p energyshare-marketplace-it stop monitoring
if ($LASTEXITCODE -ne 0) { throw "Impossible d’arrêter Monitoring de test" }
try {
    Start-Sleep -Seconds 17
    node $newman run Marketplace.postman_collection.json --folder "07 · Panne Monitoring" --env-var "testOutage=true"
    if ($LASTEXITCODE -ne 0) { throw "Scénario de panne en échec" }
} finally {
    docker compose -p energyshare-marketplace-it start monitoring
}
```

Attendre la réinscription de Monitoring dans Eureka et la propagation au cache des clients. Les temps de démarrage varient selon la machine.

```powershell
node $newman run Marketplace.postman_collection.json --folder "08 · Reprise Monitoring" --env-var "testOutage=true"
```

Pendant la panne, la publication doit renvoyer `503` et la consultation par foyer doit retourner `[]`. Après reprise, la même forme de publication retourne `201` pour un nouveau foyer et son annulation retourne `204`. Un échec de communication n’autorise pas à rejouer aveuglément un `POST`. Vérifier d’abord l’historique du foyer, car un délai dépassé côté Gateway peut précéder la fin du traitement côté serveur.

## 4. Parcours couverts

| Dossier | Requêtes définies | Contrôles |
| --- | ---: | --- |
| 01 · Démarrage et découverte | 11 | Eureka, Monitoring direct, Gateway, OpenAPI et six observations de la répartition de charge |
| 02 · Offres et surplus | 12 | Publication et modification via Feign, filtres, plafond cumulé, prix invalide, offre absente et suppression logique |
| 03 · Demandes et matching | 12 | Demande de 6 kWh puis 4 kWh, couverture partielle puis complète, prix et annulation |
| 04 · Réservation et restitution | 20 | Achat de sa propre offre refusé, stock insuffisant, lectures croisées, contrat Transaction, protections métier, double annulation |
| 05 · Confirmation simulée | 6 | Confirmation répétée sous profil `demo`, clôture de l’offre, rejet d’une deuxième transaction et d’une annulation |
| 06 · Expiration automatique | 9 | Offre et demande courtes, réservation de 1 kWh, attente du minuteur, restitution vérifiée après répétition de l’expiration |
| 07 · Panne Monitoring | 2 | Indisponibilité et absence d’offre persistée |
| 08 · Reprise Monitoring | 2 | Nouvelle publication puis annulation |

Les 74 requêtes définies couvrent les routes métier actuelles et les contrôles techniques. Le nombre réel d’appels est plus élevé car la lecture de la réservation en attente est répétée. Les réponses attendues `400`, `404`, `409` et `503` sont des succès de test lorsque le scénario exige ces codes.

### Jeu de données à expliquer à l’oral

- Le vendeur A propose 3 kWh puis réduit son offre à 2 kWh à 0,200 TND/kWh. Une publication supplémentaire de 4 kWh sur le même créneau est refusée, car 2 + 4 dépasse les 5 kWh de surplus simulé.
- Le vendeur B propose 3 kWh à 0,300 TND/kWh. Pour un besoin de 6 kWh, il manque 1 kWh. Pour 4 kWh, le matching suggère 2 kWh de A et 2 de B, soit 1,000 TND.
- L’acheteur réserve A et les deux instances relisent la même réservation. Deux annulations successives laissent 2 kWh disponibles sur A. Le volume de B est ensuite confirmé en totalité et B passe à `COMPLETED`.
- Une nouvelle réservation de 1 kWh sur A est laissée en attente. La boucle lit son statut sans modifier la base. Seulement après avoir observé `EXPIRED`, le test rejoue la commande manuelle pour contrôler l’idempotence.

## 5. Résultats vérifiés le 16 décembre 2026

| Exécution finale | Appels HTTP | Assertions réussies | Échecs |
| --- | ---: | ---: | ---: |
| Parcours principal, dossiers 01 à 06 | 85 | 154 | 0 |
| Panne de Monitoring, dossier 07 | 2 | 3 | 0 |
| Reprise, dossier 08 | 2 | 3 | 0 |
| **Total** | **89** | **160** | **0** |

Les six appels de diagnostic ont alterné entre `8084`, `8083`, `8084`, `8083`, `8084` et `8083`. Ce relevé confirme que les deux processus ont reçu du trafic. Il ne garantit pas cet ordre pour tous les passages. La réservation de démonstration est arrivée à échéance à 20 h 58 min 26,558 s UTC et a été résolue à 20 h 58 min 27,970 s UTC, soit 1,412 s plus tard.

**Lecture directe dans MongoDB après les appels HTTP**

| Documents du dernier parcours | Valeurs observées |
| --- | --- |
| Offres | A active avec 2 kWh disponibles, B terminée avec 3 kWh confirmés, une offre annulée et une expirée |
| Demandes | Une ouverte, une annulée et une expirée, toutes à 0 kWh réservés |
| Réservations | 2 kWh annulés, 3 kWh confirmés, 1 kWh expiré |
| Foyer ayant publié pendant la panne | 0 offre persistée, y compris après retour de Monitoring |

Pour reproduire la lecture, remplacer `ID_ACHETEUR` par la variable `buyer` de la session principale. Le nom de base provient des propriétés Marketplace. La commande s’exécute depuis `integration`.

```powershell
docker compose -p energyshare-marketplace-it exec -T mongo mongosh --quiet energyshare_marketplace --eval 'printjson(db.energy_reservations.find({buyerHouseholdId:"ID_ACHETEUR"},{status:1,reservedKwh:1,resolvedAt:1}).toArray())'
```

Les six suites Maven ciblées ont également réussi, soit **46 tests sans échec ni test ignoré**, dont 10 tests d’intégration MongoDB sur un autre replica set temporaire. Le détail par classe est dans le [bilan JSON](integration/resultats.json). Voir le [guide des règles métier](Regles-Metier-Matching.md) pour les rejouer. Ces tests sont comptés séparément des assertions HTTP.

## 6. Défauts découverts et corrigés

| Symptôme initial | Cause observée | Correction et nouvelle vérification |
| --- | --- | --- |
| `502` dès la première publication malgré un surplus direct de 5 kWh | Feign formatait les dates selon la langue de la JVM. Monitoring refusait par exemple `12/18/26, 8:51 PM` | [MonitoringClient](src/main/java/tn/esprit/energyshare/marketplace/client/MonitoringClient.java) force le format ISO pour les deux paramètres. La publication via Gateway renvoie `201` |
| `405` sur le POST pendant une panne | Le circuit breaker réutilise la méthode HTTP initiale. La route de secours acceptait exclusivement GET et renvoyait un succès en mode dégradé | [FallbackController](../../api-gateway/src/main/java/tn/esprit/energyshare/gateway/controller/FallbackController.java) accepte les méthodes transférées pour Marketplace et renvoie `503`. GET, POST, PUT, PATCH et DELETE ont été vérifiés directement sur cette route |
| Risque de `502` lorsqu’aucune instance Monitoring n’est disponible | Une réponse Feign `503` pouvait passer dans le traitement générique | [MonitoringVerificationService](src/main/java/tn/esprit/energyshare/marketplace/service/MonitoringVerificationService.java) conserve le statut `503`. Le test de panne confirme le résultat visible via la Gateway, sans distinguer tous les chemins internes d’erreur |

Les chiffres de la section 5 correspondent aux scénarios rejoués après correction. Les deux essais initiaux en échec sont expliqués ici pour faciliter le diagnostic.

## 7. Limites et arrêt du laboratoire

- Monitoring répond réellement via HTTP et Feign, mais son [calcul de surplus](../energy-monitoring-service/src/main/java/tn/esprit/energyshare/monitoring/service/impl/EnergySurplusQueryServiceImpl.java) renvoie encore 5 kWh fixes. Le test ne valide pas le calcul à partir de relevés PostgreSQL.
- La confirmation du profil `demo` simule une décision de Transaction. La lecture du DTO est vérifiée. Les échanges réels avec Transaction, RabbitMQ, Keycloak et le RAG ne font pas partie de cette pile.
- L’indisponibilité testée concerne Monitoring. Le parcours ne mesure pas une panne du serveur Eureka ou une coupure du replica set. Le replica set de test contient un seul nœud.
- Le test a utilisé des JAR reconstruits. Si la pile habituelle utilise des images Docker plus anciennes, elle ne bénéficie des corrections qu’après reconstruction et redémarrage des services concernés.
- Les données d’essai sont temporaires. Pour supprimer uniquement le laboratoire depuis `integration`, utiliser la commande suivante. Ne pas lancer cette commande sur le fichier Compose principal.

```powershell
docker compose -p energyshare-marketplace-it down
```

### Guides métier

[Offres](CRUD-EnergyOffer.md) · [Demandes](CRUD-EnergyRequest.md) · [Réservations](CRUD-EnergyReservation.md) · [Expiration](Expiration-Automatique.md) · [Matching et concurrence](Regles-Metier-Matching.md)
