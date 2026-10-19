package io.github._hey.order_processing_platform.payment.application;

import java.time.Instant;
import java.util.Objects;

public record PaymentConfirmationResult(
		String messageId,
		String orderId,
		boolean succeeded,
		Instant occurredAt
) {

	public PaymentConfirmationResult {
		Objects.requireNonNull(messageId, "messageId is required");
		Objects.requireNonNull(orderId, "orderId is required");
		Objects.requireNonNull(occurredAt, "occurredAt is required");
	}
}
