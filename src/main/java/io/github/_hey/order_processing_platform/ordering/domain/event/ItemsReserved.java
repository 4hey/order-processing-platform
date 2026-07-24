package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public record ItemsReserved(
		OrderId orderId,
		Instant occurredAt
) implements DomainEvent {

	public ItemsReserved {
		if (orderId == null) {
			throw new DomainException("orderId is required");
		}
		EventTimeValidator.validate(occurredAt, "occurredAt");
	}
}
