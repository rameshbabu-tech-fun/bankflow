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
./mvnw -pl account-service spring-boot:run        # start one service
curl localhost:8081/actuator/health               # {"status":"UP"}
```

## Progress

| Day | What was added |
|---|---|
| 1 | Maven multi-module skeleton, `Money` value type with unit tests, health checks on every service, GitHub Actions CI with JaCoCo coverage |

## Roadmap

- [ ] Week 1 (in progress): project foundation and the account service
- [ ] Week 2: transfers, double-entry ledger, idempotency and limits
- [ ] Week 3: transactional outbox, Kafka events, notifications, Keycloak security, gateway
- [ ] Week 4: resilience, observability, Docker and Kubernetes, AWS deployment guide

## Design notes

- **Money is never a `double`.** `Money` wraps `BigDecimal` with an explicit currency, normalizes to the currency's
  scale and refuses to mix currencies.
- **Virtual threads** are enabled for request handling (`spring.threads.virtual.enabled=true`).

## License

[MIT](LICENSE)
