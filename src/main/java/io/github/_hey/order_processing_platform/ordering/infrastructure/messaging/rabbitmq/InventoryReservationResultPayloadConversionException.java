package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

class InventoryReservationResultPayloadConversionException extends RuntimeException {

	InventoryReservationResultPayloadConversionException(String message) {
		super(message);
	}

	InventoryReservationResultPayloadConversionException(String message, Throwable cause) {
		super(message, cause);
	}
}
