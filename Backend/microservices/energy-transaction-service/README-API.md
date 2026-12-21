# transaction-service - guide rapide

## Lancer
```bash
docker compose up -d          # PostgreSQL + RabbitMQ
./mvnw spring-boot:run        # http://localhost:8084
./mvnw test
```

## Identite (fournie par l'API Gateway)
Le service fait confiance aux en-tetes ajoutes par la Gateway apres validation du jeton
(il ne doit donc pas etre expose directement) :

| En-tete | Role |
|---|---|
| `X-User-Id` | obligatoire, sinon **401** |
| `X-Household-Id` | foyer de l'utilisateur (filtre de la liste) |
| `X-User-Role` | `ADMIN` ou `USER` |

## Cycle de vie
`PENDING_PAYMENT` -> `PAID` -> `COMPLETED`, annulation possible depuis `PENDING_PAYMENT` / `PAID`.
- Paiement reussi -> evenement **TransactionConfirmed** (routing key `transaction.confirmed`)
- Annulation -> evenement **TransactionCancelled** (`transaction.cancelled`) ; paiement marque `REFUNDED` si deja paye

## Tester avec curl
```bash
# creer (le Marketplace doit repondre a GET {app.marketplace.base-url}/reservations/1)
curl -i -X POST localhost:8084/api/transactions -H 'X-User-Id: 10' -H 'X-Household-Id: 100' \
  -H 'Content-Type: application/json' -d '{"reservationId":1}'

# payer (tok_declined -> 402, tok_unavailable -> 503)
curl -i -X POST localhost:8084/api/transactions/1/payments -H 'X-User-Id: 10' \
  -H 'Content-Type: application/json' -d '{"method":"CARD","cardToken":"tok_ok"}'

# cloturer (vendeur), justificatif, historique
curl -i -X PATCH localhost:8084/api/transactions/1/complete -H 'X-User-Id: 20'
curl -i localhost:8084/api/transactions/1/receipt -H 'X-User-Id: 10'
curl -i localhost:8084/api/transactions/1/history -H 'X-User-Id: 10'

# liste filtree et paginee
curl -i 'localhost:8084/api/transactions?status=PAID&page=0&size=10' -H 'X-User-Id: 10' -H 'X-Household-Id: 100'
```


## API CRUD et cycle de vie

Toutes les routes sont sous `/api/transactions` et exigent les en-tetes d'identite ci-dessus.

| Operation | Methode et route | Description |
|---|---|---|
| Create | `POST /api/transactions` | Cree une transaction a partir d'un `reservationId` valide ; reponse `201 Created` avec l'en-tete `Location` |
| Read all | `GET /api/transactions` | Liste paginee, filtrable par `status`, `from` et `to` |
| Read one | `GET /api/transactions/{id}` | Consulte une transaction |
| Update / payer | `POST /api/transactions/{id}/payments` | Enregistre une tentative de paiement et fait evoluer le statut si le paiement reussit |
| Update / cloturer | `PATCH /api/transactions/{id}/complete` | Cloture l'echange apres paiement |
| Update / annuler | `PATCH /api/transactions/{id}/cancel` | Annule la transaction et rembourse de facon simulee si necessaire |
| Read history | `GET /api/transactions/{id}/history` | Consulte l'historique |
| Read receipt | `GET /api/transactions/{id}/receipt` | Genere le justificatif apres cloture |

Il n'y a volontairement pas de `DELETE` physique ni de `PUT` libre : une transaction financiere doit conserver son historique et ses paiements. L'annulation est une operation metier (`PATCH .../cancel`) qui conserve la trace.

### Docker dans le projet complet

Le `Dockerfile` suit le meme principe que Marketplace et Monitoring : il lance le JAR deja construit dans une image JRE.
Depuis le dossier du microservice, construire d'abord le JAR :
```bash
./mvnw clean package -DskipTests
```
Puis, depuis la racine `EnergyShare-DAS_i11-g5`, lancer l'infrastructure et les services :
```bash
docker compose up -d --build transaction-postgres transaction-rabbitmq energy-transaction-service
```
Le service Transaction est expose sur `8084`, s'enregistre dans Eureka sous le nom `transaction-service`, et utilise PostgreSQL et RabbitMQ dedies.
