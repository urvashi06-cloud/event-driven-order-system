package com.example.inventoryservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

// Idempotency record: (orderId, eventType) is the natural key, not the Kafka offset, since offsets
// aren't stable across consumer group rebalances. resultPayload lets a duplicate replay the exact
// same downstream event instead of minting a new one, so consumers of *that* event stay idempotent too.
@Entity
@Table(name = "processed_events", uniqueConstraints = @UniqueConstraint(columnNames = {"orderId", "eventType"}))
@Getter
@Setter
@NoArgsConstructor
public class ProcessedEvent {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(nullable = false)
    private UUID orderId;

    @Column(nullable = false)
    private String eventType;

    @Lob
    @Column(nullable = false)
    private String resultPayload;

    @Column(nullable = false)
    private Instant processedAt = Instant.now();

    public ProcessedEvent(UUID orderId, String eventType, String resultPayload) {
        this.orderId = orderId;
        this.eventType = eventType;
        this.resultPayload = resultPayload;
    }
}
