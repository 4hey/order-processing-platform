package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

record PaymentConfirmationRequiredPayload(
		String messageId,
		String orderId,
		String customerId,
		String paymentMethodId,
		String occurredAt
) {
}
