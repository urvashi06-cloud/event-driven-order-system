package com.example.inventoryservice.repository;

import com.example.inventoryservice.domain.ProcessedEvent;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, UUID> {

    Optional<ProcessedEvent> findByOrderIdAndEventType(UUID orderId, String eventType);
}
