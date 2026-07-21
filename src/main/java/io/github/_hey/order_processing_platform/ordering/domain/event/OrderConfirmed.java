package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public record OrderConfirmed(
		OrderId orderId,
		CustomerId customerId,
		Instant confirmedAt,
		Instant occurredAt
) implements DomainEvent {

	public OrderConfirmed {
		if (orderId == null) {
			throw new DomainException("orderId is required");
		}
		if (customerId == null) {
			throw new DomainException("customerId is required");
		}
		EventTimeValidator.validate(confirmedAt, "confirmedAt");
		EventTimeValidator.validate(occurredAt, "occurredAt");
	}
}
