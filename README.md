# EnergyShare — Smart Solar Energy Sharing Platform

![Java](https://img.shields.io/badge/Java-17-orange) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-Backend-6DB33F) ![React](https://img.shields.io/badge/React-Frontend-61DAFB) ![Python](https://img.shields.io/badge/Python-AI-3776AB) ![MongoDB](https://img.shields.io/badge/MongoDB-Database-47A248) ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Database-4169E1) ![RabbitMQ](https://img.shields.io/badge/RabbitMQ-Messaging-FF6600)



## Project overview

**EnergyShare** is an academic microservices-based platform designed to explore how households in Tunisia could monitor solar electricity production, identify surplus energy, and participate in a simulated local energy-sharing marketplace.

The project addresses the challenges of growing electricity demand and power interruptions, particularly during periods of high summer consumption. It proposes a digital approach to improving the visibility, coordination and potential use of locally produced renewable energy.

> **Academic prototype:** EnergyShare simulates energy offers, reservations, exchanges and transactions. It does not physically transfer electricity between households or authorize energy trading outside applicable Tunisian regulations.

## Project objectives

- Visualize solar production, consumption and estimated surplus.
- Publish and discover surplus-energy offers.
- Coordinate simulated reservations and exchanges.
- Track simulated transactions and their status.
- Provide AI-assisted recommendations and energy-related assistance.
- Demonstrate dynamic service discovery, load balancing and fault tolerance.



### Architecture principles

- **Database per service:** each business service owns its domain data; databases are not shared between business domains.
- **Loose coupling:** REST APIs and asynchronous events support service-to-service communication.
- **Single frontend entry point:** the API Gateway routes frontend requests to backend services.
- **Independent deployment:** multiple instances of a service can run under the same discovery name.
- **Resilience:** load balancing and circuit breakers limit the impact of unavailable instances.
- **Security:** centralized identity and access management with Keycloak is part of the target architecture; integration status must be verified per service.

## Business microservices

### 1. User & Household Service

Manages users, household profiles, solar installations, participation status and energy preferences. It exposes household information required by authorized services.

**Stack:** Spring Boot, Spring Data JPA, PostgreSQL, Eureka Client.

### 2. Energy Monitoring Service

Records or simulates solar production and consumption measurements, calculates energy balances and estimated surplus, and provides historical readings, statistics and alerts.

**Stack:** Spring Boot, REST APIs, Eureka Client. Persistence configuration is documented in the service module.

### 3. Energy Marketplace Service

Manages surplus-energy offers, energy requests, reservations, available quantities and reservation statuses. It coordinates with other services through APIs and marketplace events.

**Stack:** Spring Boot, Spring Data MongoDB, MongoDB, OpenFeign, RabbitMQ, Eureka Client.

### 4. Energy Transaction Service

Handles the lifecycle of simulated exchanges associated with marketplace reservations, including confirmation, cancellation, payment simulation, receipts and transaction history.

**Stack:** Spring Boot, Spring Data JPA, PostgreSQL, RabbitMQ, Eureka Client.

### 5. AI Energy Optimization Service / RAG Assistant

Provides intelligent assistance through a Python/Flask retrieval-augmented generation (RAG) assistant. Energy production and demand forecasting, offer matching and optimization recommendations are broader project objectives; their implementation status should be documented separately.

**Stack:** Python, Flask, RAG, Eureka registration.

## Technology stack

| Layer | Technologies |
| --- | --- |
| Frontend | React, Vite, JavaScript, CSS |
| Java backend | Java 17, Spring Boot, Spring Web |
| AI backend | Python, Flask, RAG |
| API routing | Spring Cloud Gateway |
| Service discovery | Netflix Eureka |
| Load balancing | Spring Cloud LoadBalancer |
| Fault tolerance | Resilience4j, Circuit Breaker, Fallback |
| Persistence | PostgreSQL, MongoDB, Spring Data JPA, Spring Data MongoDB |
| Synchronous communication | REST APIs, OpenFeign |
| Asynchronous communication | RabbitMQ |
| API documentation and testing | Swagger UI, OpenAPI, Postman, Spring Boot Actuator |
| Development | Git, GitHub, Maven, npm, Docker (where used) |
| Target / optional integrations | Keycloak, Spring Cloud Config |

## Distributed architecture and resilience

| Mechanism | Purpose |
| --- | --- |
| Eureka | Registers and discovers service instances dynamically. |
| API Gateway | Provides a single entry point for backend API requests. |
| Dynamic routing | Resolves `lb://` service names using discovery information. |
| Load balancing | Distributes requests across available instances using Spring Cloud LoadBalancer. |
| Circuit breaker | Temporarily interrupts calls to a failing service when configured failure thresholds are reached. |
| Fallback | Returns a controlled degraded response when a protected call fails. |
| Recovery | Allows trial calls in HALF_OPEN before returning to CLOSED when successful. |


Multiple instances improve application-level availability, but do not eliminate shared database, broker or infrastructure failure risks.

## Service ports

| Service | Primary port | Secondary test port |
| --- | ---: | ---: |
| Eureka Server | 8761 | — |
| API Gateway | 8090 | — |
| User & Household | 8081 | 8087 (proposed) |
| Energy Monitoring | 8082 | 8085 |
| Energy Marketplace | 8083 | 8086 |
| Energy Transaction | 8084 | 8088 |
| RAG Assistant | 5006 | — |
| React / Vite | 5173 (default) | — |

Secondary ports are intended for local resilience tests. Verify that each port is available before starting another instance.

## Getting started

### Prerequisites

- JDK 17 and Maven compatible with the project's Spring Boot / Spring Cloud versions.
- Node.js and npm compatible with Vite.
- Python and the RAG service dependencies.
- PostgreSQL and MongoDB instances.
- RabbitMQ.
- Docker and Docker Compose for modules that use containers.
- Keycloak and Config Server only when the corresponding integrations are enabled.

### Database and environment configuration

Configure each service using its own `application.properties`, environment variables or local configuration file.

| Service | Database | Local configuration |
| --- | --- | --- |
| User & Household | `household_db` | PostgreSQL, port 5432 |
| Energy Transaction | `transaction_db` | PostgreSQL, port 5433 in the local Docker setup |
| Energy Marketplace | `energyshare_marketplace` | MongoDB via the configured connection URI |


### Start the backend

1. Start the required databases and RabbitMQ. For modules with a Compose file, run `docker compose up -d` from the corresponding directory.
2. Start Config Server and Keycloak if required by the active configuration.
3. Start Eureka Server and open <http://localhost:8761>.
4. Start the business microservices from their respective modules using IntelliJ or Maven:

```bash
mvn spring-boot:run
```

5. Configure [RAG Assistant](Backend/microservices/rag-assistant-service/README.md) and run these commands from its folder in PowerShell:

```powershell
.\venv\Scripts\python.exe -m flask --app run:app db upgrade
.\venv\Scripts\python.exe -m app.rag.load_data
.\venv\Scripts\python.exe run.py
```

6. Verify the registered services in Eureka, then start API Gateway on port 8090.

### Run the frontend

```bash
cd Frontend/energyshare-react
npm install
npm run dev
```

Open the address displayed by Vite, usually <http://localhost:5173>.

## API documentation

The API Gateway is available at <http://localhost:8090>. Swagger UI is available at <http://localhost:8090/swagger-ui.html> when the configured documentation routes are active.

| Domain | Gateway path |
| --- | --- |
| Energy Monitoring | `/api/readings`, `/api/balances`, `/api/alerts`, `/api/statistics` |
| Energy Marketplace | `/api/offers`, `/api/requests`, `/api/reservations` |
| Energy Transaction | `/api/transactions` |
| RAG Assistant | `/api/ai/chat`, `/rag/health` |
| Household | `/api/households` (proposed route; verify controller mappings) |

Protected endpoints require the appropriate authentication credentials. A diagnostic endpoint is not a substitute for testing authenticated business operations.

## Testing and validation

### Start a second instance

For a Spring Boot module, run another instance with a different port, for example for Transaction Service:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8088
```

Both instances must use the same application name and distinct Eureka instance identifiers. Verify that both are registered as UP.

### Resilience test scenarios

| Test | Procedure | Expected result |
| --- | --- | --- |
| Service discovery | Inspect the Eureka dashboard | Both instances registered as UP |
| Dynamic routing | Call the Gateway endpoint | Request reaches the intended service |
| Load balancing | Repeat calls to an instance diagnostic endpoint | Both instance ports appear in responses |
| Partial failure | Stop one instance | Remaining instance serves requests after discovery updates |
| Total failure | Stop both instances | Configured fallback response is returned |
| Circuit breaker | Generate repeated failures | Logs or metrics confirm CLOSED to OPEN transition |
| Recovery | Restart an instance and allow the configured wait period | Successful trial calls allow the circuit to close |

Example Transaction diagnostic request:

```bash
curl http://localhost:8090/api/transactions/instance
```

Repeat the request to observe responses from ports 8084 and 8088. The diagnostic endpoint must be available in the test configuration.

A fallback response alone does not prove that the circuit breaker is OPEN. Use Resilience4j logs or metrics to verify state transitions. Eureka UP status alone does not prove end-to-end connectivity.

Test screenshots and observed results should be maintained in the project's technical validation report. The table above describes expected behavior, not a claim that every scenario has passed.

## Team collaboration

EnergyShare is developed collaboratively, with responsibilities divided by microservice and shared infrastructure. Contributions should be committed to feature branches and reviewed before merging into the main branch.


