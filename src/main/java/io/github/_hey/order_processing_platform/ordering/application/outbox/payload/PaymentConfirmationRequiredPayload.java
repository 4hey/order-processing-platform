package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

public record PaymentConfirmationRequiredPayload(
		String messageId,
		String orderId,
		String customerId,
		String occurredAt
) implements OutboxPayload {
}
