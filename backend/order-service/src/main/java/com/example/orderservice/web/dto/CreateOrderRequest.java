package com.example.orderservice.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record CreateOrderRequest(
        @NotBlank String customerId,
        @NotBlank String product,
        @Min(1) int quantity) {
}
