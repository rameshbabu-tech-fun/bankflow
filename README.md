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
    trf -- move money --> acc
    acc --- accdb[(PostgreSQL)]
    trf --- trfdb[(PostgreSQL)]
    trf -- transfer posted --> kafka{{Kafka}}
    kafka --> notif[notification-service<br/>:8083]
    notif --- notifdb[(PostgreSQL)]
    kc[Keycloak<br/>OAuth2 / JWT] -.-> gw & acc & trf
```

| Module | Responsibility |
|---|---|
| `common` | Shared domain types, such as `Money` (currency-safe amounts) |
| `common-web` | Shared by the REST services: the error format, request validation and the sign-in checks |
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
./mvnw test                                       # the fast tests; needs only Java
./mvnw verify                                     # all tests; with Docker running, also those on PostgreSQL, Kafka and Keycloak
./mvnw install -DskipTests                        # once, so services can find the shared modules
./mvnw -pl account-service spring-boot:run        # start one service
curl localhost:8081/actuator/health               # {"status":"UP"}
```

**Every API request needs an access token** (since Day 14). So start Keycloak first, see
[Sign in with Keycloak](#sign-in-with-keycloak-day-14), and run this in the terminal where you use `curl`, in the
project's folder:

```bash
ADA="Authorization: Bearer $(keycloak/token.sh ada)"                   # the demo customer
SERVICE="Authorization: Bearer $(keycloak/token.sh transfer-service)"  # for the ledger examples
```

The tokens work for 30 minutes. After that you get `401`; run the two lines again.

The examples up to Day 14 call each service directly, on port 8081 or 8082. Real clients use the gateway on port 8080, see
[Use one address for everything](#use-one-address-for-everything-day-15).

### Look at the account-service database (Day 2)

By default the account-service runs on an **in-memory H2 database in PostgreSQL mode**, so you need nothing
installed but Java. On startup Flyway creates the tables and loads a little demo data (2 customers, 3 accounts).
The data is gone when you stop the service.

1. Start it: `./mvnw -pl account-service spring-boot:run` and look for
   `Successfully applied 6 migrations` in the log.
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
curl -H "$ADA" "localhost:8081/api/v1/accounts?customerId=11111111-1111-1111-1111-111111111111"
curl -H "$ADA" localhost:8081/api/v1/accounts/100000000001

# Open a new savings account: 201 Created, with its address in the Location header
curl -i -H "$ADA" -X POST localhost:8081/api/v1/accounts -H "Content-Type: application/json" \
  -d '{"customerId":"11111111-1111-1111-1111-111111111111","type":"SAVINGS","currency":"USD"}'

# Freeze the demo checking account twice: 200 OK, then 409 Conflict
curl -i -H "$ADA" -X POST localhost:8081/api/v1/accounts/100000000001/freeze
curl -i -H "$ADA" -X POST localhost:8081/api/v1/accounts/100000000001/freeze
```

| Method and path | What it does |
|---|---|
| `POST /api/v1/accounts` | Open an account for an existing customer |
| `GET /api/v1/accounts/{accountNumber}` | Show one account and its balance |
| `GET /api/v1/accounts?customerId={id}` | List a customer's accounts |
| `POST /api/v1/accounts/{accountNumber}/freeze` | Block money movement |
| `POST /api/v1/accounts/{accountNumber}/unfreeze` | Make a frozen account active again |
| `POST /api/v1/accounts/{accountNumber}/close` | Close for good (balance must be zero) |

Unfreezing is only for bank staff (Day 14). Invalid input gets `400`, an unknown account or customer `404`, and an action the account's status does not allow `409`.

### See the error responses (Day 4)

Every error has the same JSON shape, the [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) "Problem Details" standard.
With the account-service running:

```bash
# Two wrong fields: 400, with one entry per field under "errors"
curl -i -H "$ADA" -X POST localhost:8081/api/v1/accounts -H "Content-Type: application/json" \
  -d '{"type":"SAVINGS","currency":"XAU"}'

# An account that does not exist: 404
curl -i -H "$ADA" localhost:8081/api/v1/accounts/999999999999

# Closing an account that still holds money: 409
curl -i -H "$ADA" -X POST localhost:8081/api/v1/accounts/100000000002/close
```

The first one answers:

```json
{
  "type": "urn:bankflow:problem:invalid-request",
  "title": "Invalid request",
  "status": 400,
  "detail": "Some values are missing or not valid.",
  "instance": "/api/v1/accounts",
  "errors": [
    { "field": "currency", "message": "must be a real currency" },
    { "field": "customerId", "message": "must not be null" }
  ]
}
```

| `type` (after `urn:bankflow:problem:`) | Status | Meaning |
|---|---|---|
| `invalid-request` | 400 | The body, a field, a query parameter or the account number is not valid |
| `account-not-found`, `customer-not-found` | 404 | No such account or customer |
| `account-state` | 409 | The account's status or balance does not allow the action |
| `insufficient-funds` | 409 | The paying account holds less than the transfer amount |
| `currency-mismatch` | 409 | The amount and both accounts are not all in the same currency |
| `concurrent-update` | 409 | Another request changed the account at the same moment; load it again and retry |
| `idempotency-key-reused` | 422 | The `Idempotency-Key` already belongs to a different transfer (Day 8) |
| `not-signed-in` | 401 | No access token, or one that is expired or not valid (Day 14) |
| `not-allowed` | 403 | The role of the user does not allow this request (Day 14) |
| `sign-in-unavailable` | 503 | The token cannot be checked because Keycloak does not answer (Day 14) |
| `internal-error` | 500 | Unexpected failure; details are only in the server log |

Errors that Spring itself detects, such as an unsupported method, have the same shape without a bankflow `type`.

### Read an account statement (Day 5)

The demo accounts now have some history. With the account-service running:

```bash
# Newest entries first, three per page; then the next page
curl -H "$ADA" "localhost:8081/api/v1/accounts/100000000001/statement?size=3"
curl -H "$ADA" "localhost:8081/api/v1/accounts/100000000001/statement?size=3&page=1"

# Money that went out in January, 50 USD or more
curl -H "$ADA" "localhost:8081/api/v1/accounts/100000000001/statement?from=2026-01-01&to=2026-01-31&type=DEBIT&minAmount=50"

# Two wrong parameters: 400, naming both
curl -i -H "$ADA" "localhost:8081/api/v1/accounts/100000000001/statement?type=GIFT&page=first"
```

The third one answers:

```json
{
  "accountNumber": "100000000001",
  "currency": "USD",
  "entries": [
    {
      "id": "eeeeeeee-0001-0000-0000-000000000003",
      "transactionId": null,
      "bookedAt": "2026-01-20T10:00:00Z",
      "type": "DEBIT",
      "amount": 1200.00,
      "balanceAfter": 2600.00,
      "description": "Rent January"
    }
  ],
  "page": 0,
  "size": 20,
  "totalEntries": 1,
  "totalPages": 1
}
```

`GET /api/v1/accounts/{accountNumber}/statement` takes these parameters, all optional and freely combined:

| Parameter | Meaning |
|---|---|
| `from`, `to` | First and last day, both included, as `YYYY-MM-DD` in UTC |
| `type` | `CREDIT` (money in) or `DEBIT` (money out) |
| `minAmount`, `maxAmount` | Amount limits, both included |
| `page`, `size` | Page number from 0 (default 0) and entries per page, 1 to 100 (default 20) |

Statements are read-only. The demo entries are older than the ledger, so their `transactionId` is null; every transfer
(Day 7) adds new entries that have one.

### Look at transfers (Day 6)

The transfer-service now has its own database with a `transfer` table. The REST API came on Day 9;
this section looks at the demo data and the tests:

1. Run `./mvnw -pl transfer-service spring-boot:run` (after the `install` step above).
2. Open <http://localhost:8082/h2-console> and connect with JDBC URL `jdbc:h2:mem:transfers`, user `sa`, empty
   password.
3. Try:
   ```sql
   -- One demo transfer per status
   SELECT from_account_number, to_account_number, amount, currency, status, rejection_reason FROM transfer;

   -- Refused by the database: a rejected transfer cannot become posted and keep its rejection reason
   UPDATE transfer SET status = 'POSTED' WHERE status = 'REJECTED';
   ```

To run only this service's tests: `./mvnw -pl transfer-service -am test`.

```mermaid
stateDiagram-v2
    [*] --> PENDING: request
    PENDING --> POSTED: post
    PENDING --> REJECTED: reject, with a reason
    POSTED --> [*]
    REJECTED --> [*]
```

A transfer needs two different 12-digit account numbers and a positive amount; the description is optional, up to 140
characters. Moving the money is the job of the ledger in the account-service (Day 7).

### Move money through the ledger (Day 7)

The account-service can now move money between two accounts. With it running:

```bash
# Move 250 USD from Ada's checking to her savings account: 201 Created
curl -i -H "$SERVICE" -X POST localhost:8081/api/v1/ledger/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000001","toAccountNumber":"100000000002","amount":250,"currency":"USD","description":"Monthly savings"}'

# The newest line of each statement: a DEBIT and a CREDIT with the same transactionId
curl -H "$ADA" "localhost:8081/api/v1/accounts/100000000001/statement?size=1"
curl -H "$ADA" "localhost:8081/api/v1/accounts/100000000002/statement?size=1"

# Too much money: 409 insufficient-funds. To a frozen account: 409 account-state. Nothing moves.
curl -i -H "$SERVICE" -X POST localhost:8081/api/v1/ledger/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000001","toAccountNumber":"100000000002","amount":99999,"currency":"USD"}'
curl -i -H "$SERVICE" -X POST localhost:8081/api/v1/ledger/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000001","toAccountNumber":"100000000003","amount":10,"currency":"USD"}'
```

To check the books, run this in the H2 console (see Day 2). Every transaction has two entries that add up to zero:

```sql
SELECT transaction_id, COUNT(*) AS entries,
       SUM(CASE type WHEN 'CREDIT' THEN amount ELSE -amount END) AS total
FROM statement_entry WHERE transaction_id IS NOT NULL GROUP BY transaction_id;
```

This endpoint is internal: the transfer-service calls it (Day 9). Every request needs an `Idempotency-Key`, see
Day 8.

### Send the same transfer twice (Day 8)

When a request times out, the caller cannot know whether the money moved. So it chooses a UUID per transfer and sends
it as `Idempotency-Key`; repeating the request with the same key is always safe. With the account-service running:

```bash
KEY=$(uuidgen)

# Run this one twice: both answers have the same transactionId, and 25 USD moves only once
curl -i -H "$SERVICE" -X POST localhost:8081/api/v1/ledger/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $KEY" \
  -d '{"fromAccountNumber":"100000000001","toAccountNumber":"100000000002","amount":25,"currency":"USD"}'
curl -H "$ADA" localhost:8081/api/v1/accounts/100000000001

# The same key for another amount: 422 idempotency-key-reused
curl -i -H "$SERVICE" -X POST localhost:8081/api/v1/ledger/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $KEY" \
  -d '{"fromAccountNumber":"100000000001","toAccountNumber":"100000000002","amount":30,"currency":"USD"}'
```

| Request | Answer |
|---|---|
| New key | `201`, the money moves |
| Same key, same transfer | `201` with the first answer again, nothing moves |
| Same key, different transfer | `422 idempotency-key-reused` |
| Same key after a refusal, such as `insufficient-funds` | Tried again, because a refused transfer does not use up its key |
| No key, or not a UUID | `400` |

Transfers that clash with another update are now tried again automatically, up to 4 times; only then does the caller get
`409 concurrent-update`. To see clashes forced at an exact moment, read and run `LedgerClashTest`:

```bash
./mvnw -pl account-service -am test -Dtest=LedgerClashTest -Dsurefire.failIfNoSpecifiedTests=false
```

In the transfer-service each transfer also stores a unique idempotency key, which its REST API uses (Day 9).

### Make a transfer (Day 9)

Customers send transfers to the transfer-service, which checks the daily limit and then asks the ledger in the
account-service to move the money. Start **both** services, each in its own terminal (after the `install` step above):

```bash
./mvnw -pl account-service spring-boot:run
./mvnw -pl transfer-service spring-boot:run
```

In a third terminal:

```bash
# 1500 USD from savings to checking: 201 Created, "status": "POSTED"
curl -i -H "$ADA" -X POST localhost:8082/api/v1/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":1500,"currency":"USD","description":"Holiday"}'

# Look it up again: use the path from the Location header
curl -H "$ADA" localhost:8082/api/v1/transfers/<id>

# Another 600 would pass the daily limit of 2000: "status": "REJECTED", "rejectionReason": "DAILY_LIMIT_EXCEEDED"
curl -i -H "$ADA" -X POST localhost:8082/api/v1/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":600,"currency":"USD"}'

# To a frozen account: "rejectionReason": "ACCOUNT_NOT_ACTIVE"
curl -i -H "$ADA" -X POST localhost:8082/api/v1/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000003","amount":10,"currency":"USD"}'
```

A refused transfer is saved too, so it is also a `201`: read `status` to know whether the money moved. Its key is used
up; to try again, for example after a deposit, send a new key.

**See it survive an outage.** Stop the account-service (Ctrl+C) and send a transfer with a key you keep:

```bash
KEY=$(uuidgen)
curl -i -H "$ADA" -X POST localhost:8082/api/v1/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $KEY" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":100,"currency":"USD"}'
```

The answer is `503 accounts-unavailable`, because nobody can say whose account it is (Day 14); nothing is saved. Start the
account-service again and repeat the same `curl`: the transfer is now `POSTED`. (The demo data starts fresh, so the
earlier 1500 are back in the savings account.)

If the connection breaks later, while the money is being moved, the answer is `503 ledger-unavailable`. Then the transfer
is already saved as `PENDING`, and the same request, sent again after 10 seconds, finishes it.
`afterAnOutageTheSameRequestFinishesTheTransfer` in `TransferApiTest` shows this.

| Method and path | What it does |
|---|---|
| `POST /api/v1/transfers` | Make a transfer; needs an `Idempotency-Key` header with a UUID |
| `GET /api/v1/transfers/{id}` | Show one transfer and its status |

Errors have the same format as in the account-service (Day 4), with these types:

| `type` (after `urn:bankflow:problem:`) | Status | Meaning |
|---|---|---|
| `invalid-request` | 400 | A field is missing or not valid; nothing was saved |
| `account-not-found` | 404 | The paying account does not exist or is not yours (Day 14) |
| `transfer-not-found` | 404 | No such transfer, or not yours |
| `transfer-in-progress` | 409 | An earlier copy of this request may still be running; send it again after `Retry-After` seconds |
| `concurrent-update` | 409 | Too many clashing requests at once; send the same request again |
| `idempotency-key-reused` | 422 | The key already belongs to a different transfer |
| `accounts-unavailable` | 503 | The paying account could not be checked, nothing was saved; send the same request again |
| `ledger-unavailable` | 503 | Saved but not finished; send the same request again after `Retry-After` seconds |

The limits are in the transfer-service's `application.yml` (`bankflow.transfers.daily-limits`): per paying account,
currency and UTC day. A currency that is not listed cannot be sent.

### Run the tests on a real PostgreSQL (Day 10)

H2 only imitates PostgreSQL. So the repository, API and ledger tests now run twice: on H2, and on a real PostgreSQL 18 that
[Testcontainers](https://testcontainers.com) starts in Docker and removes afterwards. Start Docker, then:

```bash
./mvnw verify

# Only the ledger tests on PostgreSQL, including the parallel transfers
./mvnw -pl account-service -am verify -Dtest=LedgerApiTest -Dit.test=LedgerApiPostgresIT \
  -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false
```

The first run downloads the PostgreSQL image. While the tests run, `docker ps` in another terminal shows the containers.

| Command | Without Docker | With Docker |
|---|---|---|
| `./mvnw test` | H2 tests | H2 tests |
| `./mvnw verify` | H2 tests; the PostgreSQL tests are reported as skipped | H2 and PostgreSQL tests |

On GitHub Actions the PostgreSQL tests always run: there, a missing Docker fails the build instead of skipping them.

The first run on PostgreSQL found a test that passed on H2 only by luck. It broke two database rules with one update and
expected a certain one to be reported, but PostgreSQL reports the other one first. Now each case breaks one rule.

### Watch an event leave the outbox (Day 11)

Other services must hear about every posted transfer. Saving the transfer and then sending a message is not safe: if the
service stops in between, the message is lost. So the transfer-service saves the event in its own `outbox_event` table, in
the **same database transaction** as the transfer. A background job, the relay, sends the waiting events every second.
Without Kafka, "sending" means one line in the log; Day 12 adds Kafka.

```mermaid
flowchart LR
    subgraph tx [one database transaction]
        t[transfer: POSTED]
        e[outbox_event: waiting]
    end
    e --> relay[relay<br/>every second] --> log[log, or<br/>Kafka: Day 12]
```

Start both services as on Day 9 and make a transfer:

```bash
curl -i -H "$ADA" -X POST localhost:8082/api/v1/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":25,"currency":"USD"}'
```

About a second later the log of the transfer-service shows `Published OutboxEvent[id=..., type=TransferPosted, ...]`.
To see the event itself, open the H2 console of the transfer-service (see Day 6):

```sql
SELECT type, payload, created_at, published_at FROM outbox_event;
```

A rejected transfer, for example to the frozen account `100000000003`, adds no event. The setting
`bankflow.outbox.poll-interval` says how often the relay looks; with `1h` you can watch an event wait, with an empty
`published_at`.

To run only the tests of the relay:

```bash
./mvnw -pl transfer-service -am test -Dtest=OutboxRelayTest -Dsurefire.failIfNoSpecifiedTests=false
```

### Send the events to Kafka (Day 12)

With the `kafka` profile the relay sends each event to the Kafka topic `transfer-events`. Without the profile nothing
changes: the event goes to the log, and you need nothing but Java.

1. Start Kafka, in one of two ways:
   ```bash
   # With Docker
   docker run -d --name bankflow-kafka -p 9092:9092 apache/kafka:4.2.2

   # Without Docker: download "kafka_2.13-4.2.2.tgz" from https://kafka.apache.org/downloads, unpack it, and in its folder:
   bin/kafka-storage.sh format --standalone -t "$(bin/kafka-storage.sh random-uuid)" -c config/server.properties
   bin/kafka-server-start.sh config/server.properties
   ```
2. Start both services, each in its own terminal, the second one with the profile:
   ```bash
   ./mvnw -pl account-service spring-boot:run
   ./mvnw -pl transfer-service spring-boot:run -Dspring-boot.run.profiles=kafka
   ```
3. Make a transfer, with the same `curl` as on Day 11. The log of the transfer-service now ends with the place in Kafka:
   `Published OutboxEvent[...] to transfer-events-1@0` (partition 1, position 0).
4. Read the topic (Ctrl+C stops it). Without Docker, leave out `docker exec bankflow-kafka /opt/kafka/`:
   ```bash
   docker exec bankflow-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
     --topic transfer-events --from-beginning \
     --formatter-property print.key=true --formatter-property print.headers=true
   ```

| Part of the message | Content |
|---|---|
| Key | The transfer's id; Kafka keeps messages with the same key in order |
| Header `event-id` | The event's id, the same if the event is ever sent again, so a receiver can skip it |
| Header `event-type` | `TransferPosted` |
| Value | The event as JSON: accounts, amount, currency, description, `postedAt` |

**See it survive an outage.** Stop Kafka (`docker stop bankflow-kafka`) and make another transfer. It is `POSTED` as
usual, while the log says `Could not publish ..., trying again later`. Start Kafka again (`docker start bankflow-kafka`),
and within seconds the event arrives.

The settings are in the `kafka` part of the transfer-service's `application.yml`; `KAFKA_SERVERS` points it at another
Kafka. Profiles can be combined: `postgres,kafka`. The tests with a real Kafka (`KafkaOutboxIT`) need Docker and run in
`./mvnw verify`, like those on PostgreSQL.

### Notify both customers (Day 13)

The notification-service now reads the topic `transfer-events` and tells both sides about every posted transfer. The
email or SMS is simulated: it is a line in the log, with only the last 4 digits of the account numbers.

```mermaid
flowchart LR
    topic{{transfer-events}} --> n[notification-service]
    n -- done --> msg[a message to each side]
    n -- fails --> retry[again after<br/>1, 2 and 4 seconds] --> n
    n -- broken event, or<br/>all retries failed --> dlt{{transfer-events-dlt}}
```

1. Start Kafka and both other services as on Day 12 (after the `install` step above), and in a fourth terminal:
   ```bash
   ./mvnw -pl notification-service spring-boot:run -Dspring-boot.run.profiles=kafka
   ```
2. Make a transfer, with the same `curl` as on Day 11. The log of the notification-service shows:
   ```
   Message to the owner of account ****0002: You sent 25.00 USD to account ****0001.
   Message to the owner of account ****0001: You received 25.00 USD from account ****0002.
   ```
3. To see what was sent, open <http://localhost:8083/h2-console> with JDBC URL `jdbc:h2:mem:notifications`, user `sa`,
   empty password:
   ```sql
   SELECT event_id, account_number, message, sent_at FROM notification;
   ```

**Send an event twice.** Kafka delivers at least once, so repeats are normal. Send the same event by hand, twice (without
Docker, leave out `docker exec -i bankflow-kafka /opt/kafka/`):

```bash
for i in 1 2; do
  echo 'event-id:11111111-2222-3333-4444-555555555555,event-type:TransferPosted|{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":5,"currency":"USD"}' |
    docker exec -i bankflow-kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 \
      --topic transfer-events --reader-property parse.headers=true --reader-property headers.delimiter='|'
done
```

The first one sends two messages; for the second one the log says `Already sent, skipping ...`.

**Send a broken event.** It cannot ever be processed, so it goes to the dead-letter topic at once:

```bash
echo 'event-id:11111111-2222-3333-4444-666666666666,event-type:TransferPosted|this is not JSON' |
  docker exec -i bankflow-kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 \
    --topic transfer-events --reader-property parse.headers=true --reader-property headers.delimiter='|'

# Read the dead-letter topic; the headers say where the event came from and what was wrong (Ctrl+C stops it)
docker exec bankflow-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
  --topic transfer-events-dlt --from-beginning --formatter-property print.headers=true
```

| What happens | What the service does |
|---|---|
| An event arrives again | Sends nothing; `event-id` and account number are unique in the `notification` table |
| An event of another type | Ignores it |
| Sending or the database fails | Tries again after 1, 2 and 4 seconds, then uses the dead-letter topic |
| The event is broken or incomplete | Moves it to the dead-letter topic without retries |
| Kafka is down | Waits and reconnects by itself |

Nothing reads the dead-letter topic automatically: a person decides what to do with those events. After a long outage of the
database, good events end up there too. The retry settings are in the notification-service's `application.yml`
(`bankflow.transfer-events`).

### Sign in with Keycloak (Day 14)

Until now anybody could read every account. From today each request needs an access token, a signed note from
[Keycloak](https://www.keycloak.org) that says who you are and what your role is. The services check it themselves.

```mermaid
sequenceDiagram
    actor Ada
    participant K as Keycloak
    participant T as transfer-service
    participant A as account-service
    Ada->>K: name and password
    K-->>Ada: token (CUSTOMER, Ada's customer id)
    Ada->>T: make a transfer, with her token
    T->>A: whose account is this? with Ada's token
    A-->>T: Ada's
    T->>K: sign in as transfer-service
    K-->>T: token (SERVICE)
    T->>A: move the money, with the service's token
    T-->>Ada: POSTED
```

1. Start Keycloak, in one of two ways, from the project's folder. It loads the demo users from `keycloak/bankflow-realm.json`.
   ```bash
   # With Docker
   docker run -d --name bankflow-keycloak -p 127.0.0.1:8180:8080 \
     -v "$PWD/keycloak:/opt/keycloak/data/import:ro" keycloak/keycloak:26.8.4 start-dev --import-realm

   # Without Docker, only Java: download and unpack it (once, about 200 MB), then start it in a terminal of its own
   curl -L -o /tmp/keycloak.zip https://github.com/keycloak/keycloak/releases/download/26.8.4/keycloak-26.8.4.zip
   unzip -q /tmp/keycloak.zip -d ~ && mkdir -p ~/keycloak-26.8.4/data/import
   cp keycloak/bankflow-realm.json ~/keycloak-26.8.4/data/import/
   ~/keycloak-26.8.4/bin/kc.sh start-dev --http-port=8180 --import-realm
   ```
   It is ready when <http://localhost:8180/realms/bankflow> shows some JSON.
2. Start the account-service and the transfer-service as on Day 9.
3. Get a token for each demo user:
   ```bash
   ADA="Authorization: Bearer $(keycloak/token.sh ada)"
   ALAN="Authorization: Bearer $(keycloak/token.sh alan)"
   GRACE="Authorization: Bearer $(keycloak/token.sh grace)"
   ```

| User (password is the same) | Role | May do |
|---|---|---|
| `ada`, `alan` | `CUSTOMER` | See, open, freeze and close their own accounts, and make and look up their own transfers |
| `grace` | `ADMIN` | See and manage all accounts and look up all transfers, and unfreeze accounts; cannot move money |
| `transfer-service` | `SERVICE` | Use the ledger, and nothing else |

Now try to break in:

```bash
# No token: 401. Ada: 200. Alan: 404, as if the account did not exist. Grace: 200
curl -i localhost:8081/api/v1/accounts/100000000001
curl -i -H "$ADA" localhost:8081/api/v1/accounts/100000000001
curl -i -H "$ALAN" localhost:8081/api/v1/accounts/100000000001
curl -i -H "$GRACE" localhost:8081/api/v1/accounts/100000000001

# Alan tries to pay himself from Ada's savings: 404, and nothing is saved
curl -i -X POST -H "$ALAN" localhost:8082/api/v1/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000003","amount":500,"currency":"USD"}'

# Ada goes straight to the ledger, to get around the daily limit: 403
curl -i -X POST -H "$ADA" localhost:8081/api/v1/ledger/transfers -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":5000,"currency":"USD"}'

# Alan's account is frozen. He cannot release it himself (403), but Grace can (200)
curl -i -X POST -H "$ALAN" localhost:8081/api/v1/accounts/100000000003/unfreeze
curl -i -X POST -H "$GRACE" localhost:8081/api/v1/accounts/100000000003/unfreeze
```

To look inside a token, paste the output of `keycloak/token.sh ada` into <https://jwt.io>. (Only do that with demo tokens: a
token is as good as a password until it expires.) The parts that matter here are `iss` (who issued it), `aud` (for whom:
`bankflow`), `exp` (until when), `realm_access.roles` and `customer_id`.

The users, passwords and the client secret in `keycloak/` are for local demos only. For a real installation, set
`KEYCLOAK_ISSUER` in both services and `LEDGER_CLIENT_SECRET` in the transfer-service. `keycloak/token.sh` sends the
password itself, which is fine for a demo; a real app would use Keycloak's login page.

The notification-service has no API, so it needs no sign-in. The tests with a real Keycloak (`KeycloakIT`) need Docker and
run in `./mvnw verify`.

### Use one address for everything (Day 15)

Clients should not need to know which service does what. From today they send every request to the api-gateway on port 8080. It
checks the token, counts the requests of each user, and passes the request on.

```mermaid
flowchart LR
    c([Client]) --> gw[api-gateway :8080<br/>token? too many requests?]
    gw -- /api/v1/accounts --> acc[account-service :8081]
    gw -- /api/v1/transfers --> trf[transfer-service :8082]
    trf -- ledger --> acc
```

1. Start Keycloak as on Day 14, then the three services, each in its own terminal (after the `install` step above):
   ```bash
   ./mvnw -pl account-service spring-boot:run
   ./mvnw -pl transfer-service spring-boot:run
   ./mvnw -pl api-gateway spring-boot:run
   ```
2. Get a token and use both services through port 8080:
   ```bash
   ADA="Authorization: Bearer $(keycloak/token.sh ada)"

   curl -i -H "$ADA" localhost:8080/api/v1/accounts/100000000001
   curl -i -H "$ADA" -X POST localhost:8080/api/v1/transfers -H "Content-Type: application/json" \
     -H "Idempotency-Key: $(uuidgen)" \
     -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":5,"currency":"USD"}'
   ```
3. Try what the gateway refuses:
   ```bash
   # No token: 401, and no service hears about it
   curl -i localhost:8080/api/v1/accounts/100000000001

   # The ledger is not reachable from outside: 403, even with the token of the transfer-service
   SERVICE="Authorization: Bearer $(keycloak/token.sh transfer-service)"
   curl -i -H "$SERVICE" -X POST localhost:8080/api/v1/ledger/transfers
   ```

**Send too many requests.** Twelve transfers at once, but a user may send only 10:

```bash
for i in $(seq 12); do
  curl -s -o /dev/null -w "%{http_code}\n" -H "$ADA" -X POST localhost:8080/api/v1/transfers \
    -H "Content-Type: application/json" -H "Idempotency-Key: $(uuidgen)" \
    -d '{"fromAccountNumber":"100000000002","toAccountNumber":"100000000001","amount":1,"currency":"USD"}'
done
```

The last ones answer `429` instead of `201`. (If you ran step 2 less than a minute ago, its transfer may still count.) Run the
`curl` of step 2 right afterwards to see the whole answer: the header `Retry-After: 6` says how many seconds to wait, at most.

| Limit per user | At once | Then |
|---|---|---|
| All requests | 60 | 1 per second |
| New transfers, counted on top | 10 | 1 every 6 seconds |

**Stop a service.** Press Ctrl+C in the terminal of the account-service and ask for the account again: `503 service-unavailable`.

The gateway's own errors have the same format as all others (Day 4). Errors of a service pass through unchanged.

| `type` (after `urn:bankflow:problem:`) | Status | Meaning |
|---|---|---|
| `not-signed-in`, `not-allowed`, `sign-in-unavailable` | 401, 403, 503 | As on Day 14 |
| `too-many-requests` | 429 | Not processed; send it again after `Retry-After` seconds |
| `service-unavailable` | 503 | A service did not answer. Send a transfer again with the same `Idempotency-Key` |

The limits are in the api-gateway's `application.yml` (`bankflow.rate-limits`). `ACCOUNTS_URL` and `TRANSFERS_URL` say where the
services are, and `KEYCLOAK_ISSUER` which Keycloak to trust. Ports 8081 and 8082 stay open on your computer, which is
handy for trying things; in a real installation only the gateway may be reachable from outside.

### Run a service on your own PostgreSQL

To use a PostgreSQL server instead of H2, start a service with the `postgres` profile
(`--spring.profiles.active=postgres`, settings `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`). Each service has its own
database: `accounts`, `transfers` and `notifications` by default. The profile runs only the schema migrations, never the demo data.

## Progress

| Day | What was added |
|---|---|
| 1 | Maven multi-module skeleton, `Money` value type with unit tests, health checks on every service, GitHub Actions CI with JaCoCo coverage |
| 2 | `Customer` and `Account` JPA entities with business rules, Flyway schema migration plus local demo data, Spring Data repositories, unit tests and `@DataJpaTest` repository tests (unique constraints, lazy loading, optimistic locking) |
| 3 | Account REST API (open, view, list, freeze, unfreeze, close) with Bean Validation, a transactional service layer, `@WebMvcTest` controller tests and end-to-end API tests |
| 4 | One error format for the whole API (RFC 9457 Problem Details) with field-level messages, a clean `409` when two updates clash, Mockito unit tests for the service layer and a test that provokes a real update clash |
| 5 | Account statements: filter by date, type and amount with JPA Specifications, stable paging, validated query parameters, and tests that put entries exactly on the filter limits |
| 6 | Transfer domain model in the transfer-service: `Transfer` with its statuses, rejection reasons and validation, its own Flyway-managed database whose constraints repeat the key rules, unit tests and repository tests |
| 7 | Double-entry ledger in the account-service: a transfer changes both balances and writes a matching debit and credit in one database transaction, new `insufficient-funds` and `currency-mismatch` errors, a database check against negative balances, and a test with parallel opposite transfers |
| 8 | Idempotency keys: a repeated ledger request returns the first answer and moves the money once, backed by a unique constraint; automatic retry when transfers clash (`@Retryable` around `@Transactional`); a unique key on every `Transfer`; tests that force both kinds of clash |
| 9 | Transfer REST API: the transfer-service calls the ledger over HTTP with timeouts, stores every outcome and finishes an interrupted transfer when the request is repeated; daily limits that parallel transfers cannot get around; the error format moved to a shared `common-web` module |
| 10 | Integration tests on a real PostgreSQL with Testcontainers: the repository, API, ledger and clash tests run on both H2 and PostgreSQL, a start-up test covers the `postgres` profile, and the build still works without Docker |
| 11 | Transactional outbox in the transfer-service: a posted transfer and its `TransferPosted` event are saved in one database transaction, a background relay sends waiting events at least once and in batches (`FOR UPDATE SKIP LOCKED`, so several instances do not send the same event at the same time), and tests for failures on both sides |
| 12 | Kafka publisher: with the `kafka` profile the relay sends each event to the `transfer-events` topic and marks it as published only after Kafka has confirmed it; key and headers let receivers keep order and skip repeats; the service starts and works while Kafka is down; tests on a real Kafka, including an outage |
| 13 | Notification consumer: the notification-service reads the `transfer-events` topic and sends a simulated message to both sides of a transfer; repeated events send nothing, backed by a unique constraint; retries with growing delays, then a dead-letter topic; account numbers are masked in messages and logs; tests on a real Kafka and PostgreSQL |
| 14 | Sign-in with Keycloak: every request needs a JWT access token, with the roles `CUSTOMER`, `ADMIN` and `SERVICE`; customers reach only their own accounts and transfers, and someone else's look as if they did not exist; the transfer-service signs in as itself to use the ledger; 401 and 403 in the common error format; tests for every rule, and with tokens of a real Keycloak |
| 15 | API gateway with Spring Cloud Gateway: one address for accounts and transfers, a token check before anything reaches a service, and no way to the ledger from outside; rate limits per user, stricter for new transfers, with `429` and `Retry-After`; a clear `503` when a service does not answer; tests over real HTTP against stand-in services, and with tokens of a real Keycloak |

## Roadmap

- [x] Week 1: project foundation and the account service (Days 1 to 5)
- [x] Week 2: transfers, double-entry ledger, idempotency and limits (Days 6 to 10)
- [x] Week 3: transactional outbox, Kafka events, notifications, Keycloak security, gateway (Days 11 to 15)
- [ ] Week 4: resilience, observability, Docker and Kubernetes, AWS deployment guide

## Design notes

- **Money is never a `double`.** `Money` wraps `BigDecimal` with an explicit currency, normalizes to the currency's
  scale and refuses to mix currencies.
- **Accounts guard their own balance.** There is no `setBalance`: money moves only through `deposit` and `withdraw`,
  which reject non-positive amounts, other currencies, overdrafts and frozen or closed accounts. An account can only
  close at a zero balance.
- **Every movement has two sides.** One method creates the debit and the credit from the same amount, so the ledger
  cannot get out of balance. Balances, transaction and entries are saved together or not at all.
- **A transfer finishes once.** It goes from `PENDING` to `POSTED` or `REJECTED` and then never changes. The Java code
  and the version check guard this, and the database refuses combinations that make no sense, such as a posted
  transfer with a rejection reason.
- **Each service owns its data.** The transfer-service knows accounts only by number and never reads the
  account-service's tables.
- **Optimistic locking** (`@Version`) on customers, accounts and transfers: two concurrent updates to the same account
  cannot silently overwrite each other. The later one fails; ledger transfers are then retried in a new database
  transaction, other updates get a `409`.
- **The database decides who was first.** Looking up an idempotency key is not enough when two copies of a request run
  at once: both could find nothing. The unique constraint lets one win, and the other returns the winner's answer.
- **Accounts are always updated in the same order** (Hibernate's `order_updates`), so two opposite transfers at the same
  moment cannot deadlock.
- **Save first, then call.** A transfer is committed as `PENDING` before the ledger is called, and no database
  transaction stays open during the call. After a crash or timeout the request can be repeated: the ledger knows the
  transfer's id as its key, so the money moves once.
- **One attempt at a time.** A repeated request may ask the ledger again only when the previous attempt must be over.
  Otherwise one copy could hear "insufficient funds" while another, after a deposit, moves the money.
- **Events are saved, then sent.** The event is written in the transaction that posts the transfer, so neither can exist
  without the other. The relay marks an event as published only after sending it. A crash in between sends it again, so
  every event has an id by which receivers can ignore a repeat.
- **Kafka may be down.** Transfers do not need it: events wait in the outbox. The producer gives up after seconds, not
  Kafka's usual two minutes, because the relay holds a database transaction while it waits.
- **Receiving twice, notifying once.** The notification-service saves which account got a message for which event, in the
  same transaction that sends it, and writes that row first: a second instance with the same event waits at the unique
  constraint and then sends nothing. Only a crash between sending and the commit can repeat a message.
- **One bad event must not stop the others.** Retries block the partition for a few seconds, which keeps the order; then the
  event moves to the dead-letter topic. If even that fails, it is tried again, so no event is dropped.
- **Services share a message format, not code.** The notification-service has its own small `TransferPosted` with only the
  fields it needs and ignores the rest, so both services can be released separately.
- **The daily limit is checked under a lock** on the paying account's row, so parallel transfers cannot each see room for
  themselves. Pending transfers count, because their money may still move.
- **One place turns exceptions into HTTP.** Business exceptions know nothing about status codes; each service's
  `ApiExceptionHandler` maps them, so every error looks the same and unexpected ones never leak internals.
- **Two checks for each request.** The role decides which addresses a user may call, in one list per service; an address
  that is not on it is refused. Whose account it is depends on the data, so the service layer checks that.
- **"Not yours" looks like "not found".** A `403` would tell a stranger that the account number exists.
- **The customer id comes from the token, never from the request.** Keycloak signs it, and only an administrator can change
  it there.
- **The transfer-service uses two tokens.** It asks whose account it is with the customer's own token, so it sees no more
  than they do. It moves money with its own token, because customers must not reach the ledger directly.
- **Checking a token needs no call.** The services load Keycloak's public keys once and keep them for a while, so a short
  outage of Keycloak stops new sign-ins but not the people who already have a token.
- **The gateway checks tokens, and the services check them again.** The gateway keeps strangers out early; the services do not
  rely on it, because someone inside the network could go around it.
- **Requests are counted per user, not per address.** Many customers can share one internet address, and a new token does not
  reset the count. Each running gateway counts for itself, in memory; with several of them, the counts would have to move to a shared
  store such as Redis.
- **The gateway never repeats a request by itself.** After a timeout nobody knows what the service has done, so the client
  decides, and the `Idempotency-Key` makes that safe.
- **Flyway owns the schema.** Hibernate runs with `ddl-auto: validate`, so an entity that drifts from the SQL fails
  at startup and in the tests. Balances are `NUMERIC(19,4)`, never floating point.
- **Filters are small, combinable Specifications.** Each optional filter is one condition, so there is no repository
  method per combination. Results are sorted by time and then id, so no entry is repeated or skipped between pages.
- **Statement entries never change.** They are history; a mistake is corrected with a new entry.
- **The same tests on two databases.** Each PostgreSQL test class extends the H2 one, so a new test covers both without
  extra work. H2 keeps the daily loop fast; PostgreSQL proves the locking, constraints and SQL on the real thing.
- **UUID ids assigned in Java**, so `equals`/`hashCode` are stable before and after saving.
- **The API never exposes entities.** Requests and responses are records, so internal fields stay private and the
  tables can change without breaking clients.
- **Account numbers are random**, not sequential, so they cannot be guessed or counted.
- **Virtual threads** are enabled for request handling (`spring.threads.virtual.enabled=true`).

## License

[MIT](LICENSE)
