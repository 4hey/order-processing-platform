package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public record PaymentConfirmationRequired(
		OrderId orderId,
		CustomerId customerId,
		Instant occurredAt
) implements DomainEvent {

	public PaymentConfirmationRequired {
		if (orderId == null) {
			throw new DomainException("orderId is required");
		}
		if (customerId == null) {
			throw new DomainException("customerId is required");
		}
		EventTimeValidator.validate(occurredAt, "occurredAt");
	}
}
