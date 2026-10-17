package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

final class InventoryReservationResultConsumerTopology {

	static final String EXCHANGE = "inventory.events";
	static final String SUCCEEDED_ROUTING_KEY = "inventory.reservation.succeeded";
	static final String FAILED_ROUTING_KEY = "inventory.reservation.failed";

	private InventoryReservationResultConsumerTopology() {
	}
}
