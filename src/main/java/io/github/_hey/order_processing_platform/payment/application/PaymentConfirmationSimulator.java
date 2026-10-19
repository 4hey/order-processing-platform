package io.github._hey.order_processing_platform.payment.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

public class PaymentConfirmationSimulator {

	private static final String RESULT_MESSAGE_ID_PREFIX = "payment-confirmation-result:";

	private final Set<String> failedCustomerIds;
	private final Clock clock;

	public PaymentConfirmationSimulator(Set<String> failedCustomerIds, Clock clock) {
		this.failedCustomerIds = Set.copyOf(Objects.requireNonNull(
				failedCustomerIds,
				"failedCustomerIds are required"
		));
		this.clock = Objects.requireNonNull(clock, "clock is required");
	}

	public PaymentConfirmationResult confirm(PaymentConfirmationRequest request) {
		Objects.requireNonNull(request, "request is required");
		return new PaymentConfirmationResult(
				RESULT_MESSAGE_ID_PREFIX + request.messageId(),
				request.orderId(),
				!failedCustomerIds.contains(request.customerId()),
				Instant.now(clock)
		);
	}
}
