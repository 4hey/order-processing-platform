package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerOrderResponse(
        String orderId,
        String paymentMethodId,
        List<OrderLineResponse> orderLines,
        String status,
        Instant statusChangedAt,
        String cancellationReason
) {
    public record OrderLineResponse(String productId, int quantity) {
    }
}
