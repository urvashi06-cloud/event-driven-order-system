package com.example.inventoryservice.kafka;

import com.example.inventoryservice.domain.ProcessedEvent;
import com.example.inventoryservice.event.InventoryReservedEvent;
import com.example.inventoryservice.event.OrderPlacedEvent;
import com.example.inventoryservice.repository.ProcessedEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderPlacedConsumer {

    public static final String INVENTORY_RESERVED_TOPIC = "inventory.reserved";
    private static final String EVENT_TYPE = "OrderPlaced";

    private final ProcessedEventRepository processedEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "order.placed", groupId = "inventory-service")
    @Transactional
    @SneakyThrows
    public void onOrderPlaced(String payload) {
        OrderPlacedEvent event = objectMapper.readValue(payload, OrderPlacedEvent.class);

        var existing = processedEventRepository.findByOrderIdAndEventType(event.orderId(), EVENT_TYPE);
        if (existing.isPresent()) {
            log.info("Duplicate OrderPlaced for order {} (already processed at {}) — replaying cached InventoryReserved event",
                    event.orderId(), existing.get().getProcessedAt());
            kafkaTemplate.send(INVENTORY_RESERVED_TOPIC, event.orderId().toString(), existing.get().getResultPayload());
            return;
        }

        InventoryReservedEvent reserved = new InventoryReservedEvent(
                event.orderId(), event.product(), event.quantity(), Instant.now());
        String reservedPayload = objectMapper.writeValueAsString(reserved);

        processedEventRepository.save(new ProcessedEvent(event.orderId(), EVENT_TYPE, reservedPayload));

        kafkaTemplate.send(INVENTORY_RESERVED_TOPIC, event.orderId().toString(), reservedPayload);
        log.info("Reserved inventory for order {}: {} x {}", event.orderId(), event.quantity(), event.product());
    }
}
