package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

final class PaymentConfirmationResultConsumerTopology {

	static final String EXCHANGE = "payment.events";
	static final String SUCCEEDED_ROUTING_KEY = "payment.confirmation.succeeded";
	static final String FAILED_ROUTING_KEY = "payment.confirmation.failed";

	private PaymentConfirmationResultConsumerTopology() {
	}
}
