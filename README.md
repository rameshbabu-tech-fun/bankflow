# bankflow

[![CI](https://github.com/rameshbabu-tech-fun/bankflow/actions/workflows/ci.yml/badge.svg)](https://github.com/rameshbabu-tech-fun/bankflow/actions/workflows/ci.yml)
![Java 25](https://img.shields.io/badge/Java-25-orange?logo=openjdk)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot)
![License: MIT](https://img.shields.io/badge/License-MIT-blue)

A small retail-banking platform built as Spring Boot microservices: customer accounts, money transfers on a
double-entry ledger, and event-driven notifications over Kafka. It is a portfolio project that shows how I build
banking backends: clean REST APIs, careful data access, safe money handling, security and solid tests.

> **Status:** in active development, one small working slice a day. Every commit builds and passes its tests.

## Architecture (target)

```mermaid
flowchart LR
    client([Client]) --> gw[api-gateway<br/>:8080]
    gw --> acc[account-service<br/>:8081]
    gw --> trf[transfer-service<br/>:8082]
    acc --- accdb[(PostgreSQL)]
    trf --- trfdb[(PostgreSQL)]
    trf -- transfer posted --> kafka{{Kafka}}
    kafka --> notif[notification-service<br/>:8083]
    kc[Keycloak<br/>OAuth2 / JWT] -.-> gw
```

| Module | Responsibility |
|---|---|
| `common` | Shared domain types, such as `Money` (currency-safe amounts) |
| `account-service` | Customers, accounts, balances and the ledger |
| `transfer-service` | Transfers with idempotency keys, optimistic locking and daily limits |
| `notification-service` | Consumes transfer events and notifies customers |
| `api-gateway` | Single entry point: routing, JWT validation, rate limiting |

## Tech stack

Java 25 · Spring Boot 4.1 · Spring Data JPA · PostgreSQL · Flyway · Apache Kafka · Spring Security + Keycloak ·
Spring Cloud Gateway · Resilience4j · MapStruct · JUnit 5 · Mockito · AssertJ · Testcontainers · Micrometer +
OpenTelemetry · Docker · Kubernetes · GitHub Actions

## Run it

You need **Java 25**. The Maven wrapper downloads Maven for you.

```bash
./mvnw verify                                     # build everything and run all tests
./mvnw install -DskipTests                        # once, so services can find the shared `common` module
./mvnw -pl account-service spring-boot:run        # start one service
curl localhost:8081/actuator/health               # {"status":"UP"}
```

### Look at the account-service database (Day 2)

By default the account-service runs on an **in-memory H2 database in PostgreSQL mode**, so you need nothing
installed but Java. On startup Flyway creates the tables and loads a little demo data (2 customers, 3 accounts).
The data is gone when you stop the service.

1. Start it: `./mvnw -pl account-service spring-boot:run` and look for
   `Successfully applied 2 migrations` in the log.
2. Open <http://localhost:8081/h2-console> and connect with JDBC URL `jdbc:h2:mem:accounts`, user `sa`, empty
   password.
3. Try:
   ```sql
   SELECT c.first_name, a.account_number, a.type, a.status, a.balance, a.currency
   FROM account a JOIN customer c ON c.id = a.customer_id;

   SELECT version, description, success FROM flyway_schema_history;
   ```

### Try the account API (Day 3)

With the account-service running, in another terminal:

```bash
# A demo customer's accounts, then one account
curl "localhost:8081/api/v1/accounts?customerId=11111111-1111-1111-1111-111111111111"
curl localhost:8081/api/v1/accounts/100000000001

# Open a new savings account: 201 Created, with its address in the Location header
curl -i -X POST localhost:8081/api/v1/accounts -H "Content-Type: application/json" \
  -d '{"customerId":"11111111-1111-1111-1111-111111111111","type":"SAVINGS","currency":"USD"}'

# Freeze the demo checking account twice: 200 OK, then 409 Conflict
curl -i -X POST localhost:8081/api/v1/accounts/100000000001/freeze
curl -i -X POST localhost:8081/api/v1/accounts/100000000001/freeze
```

| Method and path | What it does |
|---|---|
| `POST /api/v1/accounts` | Open an account for an existing customer |
| `GET /api/v1/accounts/{accountNumber}` | Show one account and its balance |
| `GET /api/v1/accounts?customerId={id}` | List a customer's accounts |
| `POST /api/v1/accounts/{accountNumber}/freeze` | Block money movement |
| `POST /api/v1/accounts/{accountNumber}/unfreeze` | Make a frozen account active again |
| `POST /api/v1/accounts/{accountNumber}/close` | Close for good (balance must be zero) |

Invalid input gets `400`, an unknown account or customer `404`, and an action the account's status does not allow `409`.

### Use a real PostgreSQL

To use a real PostgreSQL instead, start it with the `postgres` profile
(`--spring.profiles.active=postgres`, settings `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`). That profile runs only the
schema migrations, never the demo data.

## Progress

| Day | What was added |
|---|---|
| 1 | Maven multi-module skeleton, `Money` value type with unit tests, health checks on every service, GitHub Actions CI with JaCoCo coverage |
| 2 | `Customer` and `Account` JPA entities with business rules, Flyway schema migration plus local demo data, Spring Data repositories, unit tests and `@DataJpaTest` repository tests (unique constraints, lazy loading, optimistic locking) |
| 3 | Account REST API (open, view, list, freeze, unfreeze, close) with Bean Validation, a transactional service layer, `@WebMvcTest` controller tests and end-to-end API tests |

## Roadmap

- [ ] Week 1 (in progress): project foundation and the account service (Days 1 to 3 done)
- [ ] Week 2: transfers, double-entry ledger, idempotency and limits
- [ ] Week 3: transactional outbox, Kafka events, notifications, Keycloak security, gateway
- [ ] Week 4: resilience, observability, Docker and Kubernetes, AWS deployment guide

## Design notes

- **Money is never a `double`.** `Money` wraps `BigDecimal` with an explicit currency, normalizes to the currency's
  scale and refuses to mix currencies.
- **Accounts guard their own balance.** There is no `setBalance`: money moves only through `deposit` and `withdraw`,
  which reject non-positive amounts, other currencies, overdrafts and frozen or closed accounts. An account can only
  close at a zero balance.
- **Optimistic locking** (`@Version`) on customers and accounts: two concurrent updates to the same account cannot
  silently overwrite each other; the later one fails and can be retried.
- **Flyway owns the schema.** Hibernate runs with `ddl-auto: validate`, so an entity that drifts from the SQL fails
  at startup and in the tests. Balances are `NUMERIC(19,4)`, never floating point.
- **UUID ids assigned in Java**, so `equals`/`hashCode` are stable before and after saving.
- **The API never exposes entities.** Requests and responses are records, so internal fields stay private and the
  tables can change without breaking clients.
- **Account numbers are random**, not sequential, so they cannot be guessed or counted.
- **Virtual threads** are enabled for request handling (`spring.threads.virtual.enabled=true`).

## License

[MIT](LICENSE)
