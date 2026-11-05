package io.github._hey.order_processing_platform.ordering.presentation.rest;

public record CreateOrderResponse(
        String orderId,
        String status
) {
}
