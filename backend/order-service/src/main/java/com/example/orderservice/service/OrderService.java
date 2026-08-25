package com.example.orderservice.service;

import com.example.orderservice.domain.Order;
import com.example.orderservice.domain.OutboxEvent;
import com.example.orderservice.event.OrderPlacedEvent;
import com.example.orderservice.repository.OrderRepository;
import com.example.orderservice.repository.OutboxEventRepository;
import com.example.orderservice.web.dto.CreateOrderRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

    public static final String ORDER_PLACED_TOPIC = "order.placed";

    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public Order placeOrder(CreateOrderRequest request) {
        Order order = new Order();
        order.setCustomerId(request.customerId());
        order.setProduct(request.product());
        order.setQuantity(request.quantity());
        order = orderRepository.save(order);

        OrderPlacedEvent event = new OrderPlacedEvent(
                order.getId(), order.getCustomerId(), order.getProduct(), order.getQuantity(), Instant.now());

        outboxEventRepository.save(new OutboxEvent(
                "Order", order.getId(), "OrderPlaced", ORDER_PLACED_TOPIC, writeValueAsString(event)));

        return order;
    }

    private String writeValueAsString(OrderPlacedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize " + event, e);
        }
    }
}
