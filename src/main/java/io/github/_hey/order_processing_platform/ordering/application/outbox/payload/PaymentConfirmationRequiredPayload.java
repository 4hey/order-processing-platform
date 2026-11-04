package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

public record PaymentConfirmationRequiredPayload(
		String messageId,
		String orderId,
		String customerId,
		String paymentMethodId,
		String occurredAt
) implements OutboxPayload {
}
