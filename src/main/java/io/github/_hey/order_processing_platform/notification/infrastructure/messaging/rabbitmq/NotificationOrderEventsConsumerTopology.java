package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

final class NotificationOrderEventsConsumerTopology {

	static final String EXCHANGE = "ordering.events";
	static final String ORDER_CONFIRMED_ROUTING_KEY = "order.confirmed";
	static final String ORDER_CANCELLED_ROUTING_KEY = "order.cancelled";

	private NotificationOrderEventsConsumerTopology() {
	}
}
