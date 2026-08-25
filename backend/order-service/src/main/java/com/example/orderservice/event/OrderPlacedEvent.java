package com.example.orderservice.event;

import java.time.Instant;
import java.util.UUID;

public record OrderPlacedEvent(
        UUID orderId,
        String customerId,
        String product,
        int quantity,
        Instant occurredAt) {
}
