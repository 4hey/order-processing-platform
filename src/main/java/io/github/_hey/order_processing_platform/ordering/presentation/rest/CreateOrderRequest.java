package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record CreateOrderRequest(
        @NotBlank(message = "customerId is required")
        String customerId,
        @NotBlank(message = "paymentMethodId is required")
        String paymentMethodId,
        @NotEmpty(message = "orderLines must not be empty")
        List<@NotNull(message = "orderLine is required") @Valid OrderLineRequest> orderLines
) {

    public record OrderLineRequest(
            @NotBlank(message = "productId is required")
            String productId,
            @Min(value = 1, message = "quantity must be greater than or equal to 1")
            int quantity
    ) {
    }
}
