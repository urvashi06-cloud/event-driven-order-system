package com.example.orderservice.kafka;

import com.example.orderservice.domain.OutboxEvent;
import com.example.orderservice.repository.OutboxEventRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Polls for unpublished outbox rows and relays them to Kafka. A row is marked published only after the
// broker acks the send — if the process dies mid-poll, the row is simply retried on the next tick.
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final int BATCH_SIZE = 50;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void publishPendingEvents() {
        var pending = outboxEventRepository.findByPublishedAtIsNullOrderByCreatedAtAsc(Limit.of(BATCH_SIZE));
        for (OutboxEvent event : pending) {
            UUID eventId = event.getId();
            kafkaTemplate.send(event.getTopic(), event.getAggregateId().toString(), event.getPayload())
                    .whenComplete((result, exception) -> {
                        if (exception != null) {
                            log.warn("Failed to publish outbox event {}, will retry on next poll", eventId, exception);
                            return;
                        }
                        outboxEventRepository.findById(eventId).ifPresent(published -> {
                            published.setPublishedAt(Instant.now());
                            outboxEventRepository.save(published);
                        });
                        log.info("Published outbox event {} ({}) to {}", eventId, event.getEventType(), event.getTopic());
                    });
        }
    }
}
