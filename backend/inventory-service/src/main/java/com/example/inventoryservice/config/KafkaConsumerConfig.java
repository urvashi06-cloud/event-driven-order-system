package com.example.inventoryservice.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

// Retries a failing record 3 times (1s, 2s, 4s backoff) before routing it to <topic>.DLT. Using
// Spring Kafka's built-in recoverer here instead of a hand-rolled retry loop.
@Slf4j
@Configuration
public class KafkaConsumerConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaOperations<String, String> kafkaOperations) {
        var recoverer = new DeadLetterPublishingRecoverer(kafkaOperations);

        var backOff = new ExponentialBackOff(1_000L, 2.0);
        backOff.setMaxAttempts(3);

        var errorHandler = new DefaultErrorHandler(recoverer, backOff);
        errorHandler.setRetryListeners((record, ex, deliveryAttempt) ->
                log.warn("Retry attempt {} for {}-{}@{} (key={}): {}",
                        deliveryAttempt, record.topic(), record.partition(), record.offset(), record.key(), ex.getMessage()));
        return errorHandler;
    }
}
