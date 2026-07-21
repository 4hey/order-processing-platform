package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;
import java.util.List;

import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public record InventoryReservationRequired(
		OrderId orderId,
		List<OrderLine> orderLines,
		Instant occurredAt
) implements DomainEvent {

	public InventoryReservationRequired {
		if (orderId == null) {
			throw new DomainException("orderId is required");
		}
		if (orderLines == null || orderLines.isEmpty()) {
			throw new DomainException("order lines are required");
		}
		for (OrderLine orderLine : orderLines) {
			if (orderLine == null) {
				throw new DomainException("order line is required");
			}
		}
		orderLines = List.copyOf(orderLines);
		EventTimeValidator.validate(occurredAt, "occurredAt");
	}
}
