package io.github._hey.order_processing_platform.ordering.application.command;

public sealed interface InventoryReservationResultCommand
		permits InventoryReservationSucceeded, InventoryReservationFailed, InvalidInventoryReservationResult {

	String messageId();

	String orderId();

	String messageType();
}
