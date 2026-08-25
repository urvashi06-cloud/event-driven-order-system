# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A three-service event-driven order system (Spring Boot 3.3 / Java 21, Maven multi-module) demonstrating
idempotent Kafka consumers, dead-letter handling, and the transactional outbox pattern. See `README.md` for the
architecture writeup and `docs/sequence-diagram.md` for the full event flow, including the duplicate-delivery
and poison-pill failure paths.

Top-level layout: `backend/` (the three services + parent POM), `devops/` (docker-compose + Kafka/Postgres
config), `docs/`, `frontend/` (placeholder, not started).

## Commands

All from `backend/`:

```bash
mvn compile                                  # compile all three modules
mvn -pl order-service -am spring-boot:run    # run one service (needs Kafka + Postgres up)
mvn test                                     # run all tests
mvn -pl inventory-service test               # run one module's tests
mvn -Dtest=OrderServiceTest test              # run a single test class
```

Local JDK note: this machine's default JDK is 17 (`java -version`); a JDK 21 install (`brew install
openjdk@21`) is needed to run `mvn spring-boot:run` locally. The Docker build is unaffected — each
service's `Dockerfile` pins its own `maven:3.9-eclipse-temurin-21` build image.

Full stack via Docker:

```bash
cd devops
docker compose up --build
```

## Architecture

Three Spring Boot services, one shared Postgres instance (separate database per service), one Kafka broker
(KRaft mode, no Zookeeper):

- **order-service** (`8081`) — `POST /api/orders` writes an `orders` row and an `outbox_events` row in the
  *same* `@Transactional` method (`OrderService.placeOrder`). A separate `@Scheduled` poller
  (`OutboxPublisher`, every 500ms) reads unpublished outbox rows and relays them to Kafka topic
  `order.placed`, marking `published_at` only after the broker ack — not before. This is the detail that
  makes the write-then-publish pair atomic without a distributed transaction; don't "simplify" it into a
  direct `kafkaTemplate.send()` from the controller/service, that reintroduces the exact failure mode the
  outbox exists to close.
- **inventory-service** (`8082`) — `OrderPlacedConsumer` consumes `order.placed`. Idempotency key is
  `(orderId, eventType)` stored in `processed_events`, **not the Kafka offset** (offsets aren't stable
  across consumer group rebalances). On a duplicate delivery it replays the *cached* `InventoryReserved`
  payload from `processed_events.resultPayload` rather than generating a new one — this keeps
  `notification-service` downstream idempotent too. `KafkaConsumerConfig` wires
  `DefaultErrorHandler` + `ExponentialBackOff` (1s→2s→4s, 3 attempts) + `DeadLetterPublishingRecoverer`,
  which routes exhausted records to `order.placed.DLT`.
- **notification-service** (`8083`) — stateless consumer of `inventory.reserved`, no DB, no idempotency
  tracking (a duplicate notification is an acceptable failure mode here, unlike a duplicate reservation).

Each service keeps its own copy of the event records it needs (e.g. `OrderPlacedEvent` is duplicated in
both `order-service` and `inventory-service`) — there is deliberately no shared event-contract module, so
producer and consumer can evolve independently. Events are serialized as plain JSON strings
(`StringSerializer`/`StringDeserializer` on both sides), not Spring Kafka's `JsonSerializer` with type
headers.

### Lombok + Maven annotation processing

The root `backend/pom.xml` explicitly declares Lombok under `annotationProcessorPaths` in
`pluginManagement` for `maven-compiler-plugin`. This was required, not cosmetic: with only Lombok on the
default classpath (the usual Spring Initializr setup), `@Getter`/`@Setter`/`@Slf4j` silently failed to
generate members in this multi-module reactor build under a JDK 23 host compiler targeting `--release 21`
— failures showed up as "cannot find symbol" on generated getters/setters in *other* classes, not in the
annotated class itself, which makes the root cause easy to misdiagnose. If a new module is added, make
sure it inherits from the reactor parent (or repeats this config) rather than relying on implicit
annotation processor discovery.
