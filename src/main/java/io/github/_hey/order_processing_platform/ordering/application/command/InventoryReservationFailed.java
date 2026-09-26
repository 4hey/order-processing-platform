package io.github._hey.order_processing_platform.ordering.application.command;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public record InventoryReservationFailed(
		String messageId,
		String orderId,
		String failureReason,
		Instant occurredAt
) implements InventoryReservationResultCommand {

	public static final String MESSAGE_TYPE = "InventoryReservationFailed";

	public InventoryReservationFailed {
		validateRequired(messageId, "messageId");
		validateRequired(orderId, "orderId");
		validateRequired(failureReason, "failureReason");
		validateOccurredAt(occurredAt);
	}

	@Override
	public String messageType() {
		return MESSAGE_TYPE;
	}

	private static void validateRequired(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new ApplicationException(name + " is required");
		}
	}

	private static void validateOccurredAt(Instant occurredAt) {
		if (occurredAt == null) {
			throw new ApplicationException("occurredAt is required");
		}
	}
}
