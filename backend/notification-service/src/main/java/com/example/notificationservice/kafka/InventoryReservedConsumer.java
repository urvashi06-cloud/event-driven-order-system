package com.example.notificationservice.kafka;

import com.example.notificationservice.event.InventoryReservedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

// Stateless: no DB, no idempotency tracking. A duplicate InventoryReserved just sends a duplicate
// notification here, which is an acceptable failure mode for this demo (unlike inventory reservation).
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryReservedConsumer {

    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "inventory.reserved", groupId = "notification-service")
    @SneakyThrows
    public void onInventoryReserved(String payload) {
        InventoryReservedEvent event = objectMapper.readValue(payload, InventoryReservedEvent.class);
        log.info("Notification sent to customer for order {}: {} x {} reserved", event.orderId(), event.quantity(), event.product());
    }
}
