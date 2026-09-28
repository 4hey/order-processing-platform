package io.github._hey.order_processing_platform.ordering.application.command;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public record PaymentConfirmationSucceeded(
		String messageId,
		String orderId,
		Instant occurredAt
) implements PaymentConfirmationResultCommand {

	public static final String MESSAGE_TYPE = "PaymentConfirmationSucceeded";

	public PaymentConfirmationSucceeded {
		validateRequired(messageId, "messageId");
		validateRequired(orderId, "orderId");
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
