package com.example.inventoryservice.event;

import java.time.Instant;
import java.util.UUID;

// Mirrors order-service's event contract. Duplicated deliberately: each service owns its view of the
// event schema rather than sharing a library, so producer and consumer can evolve independently.
public record OrderPlacedEvent(
        UUID orderId,
        String customerId,
        String product,
        int quantity,
        Instant occurredAt) {
}
