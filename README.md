# Event-Driven Order System

A small event-driven order processing system built to demonstrate three patterns that most portfolio
projects skip: idempotent consumers, dead-letter handling, and the transactional outbox pattern.

See [`docs/sequence-diagram.md`](docs/sequence-diagram.md) for the full request/event flow, including
the duplicate-delivery and poison-pill failure paths.

## Architecture

Three Spring Boot services communicate over Kafka:

- **order-service** (`8081`) — accepts `POST /api/orders`, persists the order, and writes an
  `OrderPlaced` event to an outbox table in the *same* DB transaction. A separate poller
  (`OutboxPublisher`, every 500ms) relays unpublished rows to Kafka and marks them published only
  after the broker acks — so an order is never lost or double-published if Kafka is briefly
  unavailable at write time.
- **inventory-service** (`8082`) — consumes `order.placed`, checks a `processed_events` table keyed
  on `(orderId, eventType)` before reserving inventory (Kafka offsets aren't a safe idempotency key
  across consumer group rebalances), then publishes `inventory.reserved`. A duplicate delivery
  replays the exact same cached event rather than minting a new one, keeping the downstream event
  stream idempotent too. Failed records retry with exponential backoff (1s → 2s → 4s) before landing
  on `order.placed.DLT`.
- **notification-service** (`8083`) — stateless consumer of `inventory.reserved`; logs that a
  notification was sent.

```
backend/            Maven multi-module reactor (Java 21, Spring Boot 3.3)
  pom.xml            parent POM
  order-service/
  inventory-service/
  notification-service/
devops/
  docker-compose.yml Kafka (KRaft, single broker) + Postgres + the three services
  docker/init-db.sql creates the per-service databases on the shared Postgres instance
docs/
  sequence-diagram.md
frontend/            placeholder — not started yet
```

### Design decisions

- **Kafka in KRaft mode** — no Zookeeper container. Simpler compose file, and what you'd actually run
  today.
- **One shared Postgres instance, one database per service** (`order_db`, `inventory_db`) — each
  service still only talks to its own database, but a single container is lighter for a local demo
  than three.
- **No shared event-contract library** — each service keeps its own copy of the event records it
  cares about (e.g. `OrderPlacedEvent` exists in both `order-service` and `inventory-service`).
  Producer and consumer can evolve independently without a shared JAR forcing lockstep releases.
- **Events are raw JSON strings on the wire**, not Spring Kafka's `JsonSerializer`/type headers.
  Keeps the producer/consumer config simple and avoids coupling consumers to a producer's fully
  qualified Java class name.

## Running locally

```bash
cd devops
docker compose up --build
```

This builds and starts Kafka, Postgres, and all three services. Each service exposes
`GET /actuator/health` once ready.

Place an order:

```bash
curl -X POST http://localhost:8081/api/orders \
  -H "Content-Type: application/json" \
  -d '{"customerId": "cust-1", "product": "widget", "quantity": 2}'
```

Then watch the logs — `docker compose logs -f order-service inventory-service notification-service`
— to see the outbox publish, the inventory reservation, and the notification, in order.

### Running a single service outside Docker

Kafka + Postgres still need to be up (`docker compose up kafka postgres`). The Docker build pins its
own JDK 21 image, but running a service directly with Maven needs a local JDK 21 — check with
`java -version`; this machine currently has JDK 17, so install JDK 21 (e.g. via `sdkman` or
`brew install openjdk@21`) before doing this:

```bash
cd backend
mvn -pl order-service -am spring-boot:run
```

## Roadmap

1. ~~Basic event flow~~ — `order-service` → `order.placed` → `inventory-service` →
   `inventory.reserved` → `notification-service`.
2. ~~Idempotent consumer~~ — `processed_events` table in `inventory-service`, keyed on
   `(orderId, eventType)`.
3. ~~Dead-letter queue~~ — `DefaultErrorHandler` + `ExponentialBackOff` + `DeadLetterPublishingRecoverer`
   in `inventory-service`.
4. ~~Transactional outbox~~ — `outbox_events` table + `OutboxPublisher` poller in `order-service`.
