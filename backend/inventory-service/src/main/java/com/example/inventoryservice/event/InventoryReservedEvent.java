package com.example.inventoryservice.event;

import java.time.Instant;
import java.util.UUID;

public record InventoryReservedEvent(
        UUID orderId,
        String product,
        int quantity,
        Instant occurredAt) {
}
