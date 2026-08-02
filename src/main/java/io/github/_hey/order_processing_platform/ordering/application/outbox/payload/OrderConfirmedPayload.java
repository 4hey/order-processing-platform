package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

public record OrderConfirmedPayload(
		String messageId,
		String orderId,
		String customerId,
		String confirmedAt,
		String occurredAt
) implements OutboxPayload {
}
