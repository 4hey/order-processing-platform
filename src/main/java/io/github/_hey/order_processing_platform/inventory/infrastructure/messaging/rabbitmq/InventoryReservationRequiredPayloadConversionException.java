package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

public class InventoryReservationRequiredPayloadConversionException extends RuntimeException {

	public InventoryReservationRequiredPayloadConversionException(String message) {
		super(message);
	}

	public InventoryReservationRequiredPayloadConversionException(String message, Throwable cause) {
		super(message, cause);
	}
}
