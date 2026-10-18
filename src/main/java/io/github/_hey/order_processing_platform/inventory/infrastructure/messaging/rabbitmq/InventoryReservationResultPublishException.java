package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

public class InventoryReservationResultPublishException extends RuntimeException {

	public InventoryReservationResultPublishException(String message, Throwable cause) {
		super(message, cause);
	}
}
