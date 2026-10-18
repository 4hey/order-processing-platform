package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

final class InventoryReservationRequiredConsumerTopology {

	static final String EXCHANGE = "ordering.events";
	static final String ROUTING_KEY = "inventory.reservation.required";

	private InventoryReservationRequiredConsumerTopology() {
	}
}
