package io.github._hey.order_processing_platform.ordering.application.command;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public record InvalidInventoryReservationResult(
		String messageId,
		String orderId,
		String messageType,
		String issueReason
) implements InventoryReservationResultCommand {

	public static final String UNKNOWN_MESSAGE_TYPE = "UNKNOWN_INVENTORY_RESERVATION_RESULT";

	public InvalidInventoryReservationResult {
		validateRequired(messageId, "messageId");
		if (messageType == null || messageType.isBlank()) {
			messageType = UNKNOWN_MESSAGE_TYPE;
		}
		validateRequired(issueReason, "issueReason");
	}

	private static void validateRequired(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new ApplicationException(name + " is required");
		}
	}
}
