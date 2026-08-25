# Sequence diagram

Happy path plus the two failure modes this system is designed to demonstrate: a duplicate delivery
(idempotent consumer) and a poison-pill message exhausting retries (dead-letter routing).

```mermaid
sequenceDiagram
    participant Client
    participant OrderService as order-service
    participant OrdersDB as Postgres (order_db)
    participant Kafka
    participant InventoryService as inventory-service
    participant InventoryDB as Postgres (inventory_db)
    participant NotificationService as notification-service

    Client->>OrderService: POST /api/orders
    OrderService->>OrdersDB: INSERT orders + outbox_events (one transaction)
    OrderService-->>Client: 201 Created

    loop OutboxPublisher, every 500ms
        OrderService->>OrdersDB: SELECT unpublished outbox rows
        OrderService->>Kafka: publish OrderPlaced (order.placed)
        Kafka-->>OrderService: ack
        OrderService->>OrdersDB: UPDATE outbox_events SET published_at = now()
    end

    Kafka->>InventoryService: deliver OrderPlaced
    InventoryService->>InventoryDB: SELECT processed_events WHERE orderId + eventType

    alt not yet processed
        InventoryService->>InventoryDB: INSERT processed_events (with result payload)
        InventoryService->>Kafka: publish InventoryReserved (inventory.reserved)
    else duplicate delivery (rebalance / redelivery)
        InventoryService->>Kafka: replay cached InventoryReserved payload
        Note right of InventoryService: idempotent consumer AND idempotent producer -<br/>downstream never sees two different reservations for one order
    end

    Kafka->>NotificationService: deliver InventoryReserved
    NotificationService->>NotificationService: log "notification sent"

    rect rgb(255, 235, 235)
        Note over InventoryService,Kafka: Failure path: listener throws
        Kafka->>InventoryService: deliver OrderPlaced
        InventoryService--xInventoryService: processing throws
        InventoryService->>InventoryService: retry (1s, 2s, 4s backoff)
        InventoryService--xInventoryService: still failing after 3 attempts
        InventoryService->>Kafka: DeadLetterPublishingRecoverer publishes to order.placed.DLT
    end
```

## Failure modes covered

- **Duplicate delivery** — a consumer group rebalance or an at-least-once redelivery sends the same
  `OrderPlaced` record twice. `inventory-service` checks `processed_events` (keyed on `orderId` +
  `eventType`, not the Kafka offset) before reserving inventory. On a duplicate it replays the exact
  `InventoryReserved` payload it produced the first time, rather than emitting a fresh one — so
  `notification-service` downstream also sees a stable, idempotent event stream.
- **Poison-pill message** — a record that fails processing is retried with exponential backoff
  (1s → 2s → 4s) via Spring Kafka's `DefaultErrorHandler`. After the final attempt it's routed to
  `order.placed.DLT` by `DeadLetterPublishingRecoverer` instead of blocking the partition forever.
- **Broker unavailable at publish time** — because the `orders` row and its `outbox_events` row are
  written in the same DB transaction, an order is never "lost" if Kafka is down when it's placed.
  `OutboxPublisher` polls for unpublished rows and only marks `published_at` after a successful
  broker ack, so a crash between insert and publish just means the row gets picked up on the next
  poll — never silently dropped, never published twice from the write side.
