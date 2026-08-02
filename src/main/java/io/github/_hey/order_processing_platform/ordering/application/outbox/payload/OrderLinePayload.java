package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

public record OrderLinePayload(
		String productId,
		int quantity
) {
}
