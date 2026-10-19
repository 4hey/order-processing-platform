package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

final class PaymentConfirmationRequiredConsumerTopology {

	static final String EXCHANGE = "ordering.events";
	static final String ROUTING_KEY = "payment.confirmation.required";

	private PaymentConfirmationRequiredConsumerTopology() {
	}
}
