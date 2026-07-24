package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;
import java.util.List;

import io.github._hey.order_processing_platform.ordering.domain.model.CancellationReason;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;

public record OrderCancelled(
		OrderId orderId,
		CustomerId customerId,
		List<OrderLine> orderLines,
		CancellationReason cancellationReason,
		Instant cancelledAt,
		Instant occurredAt
) implements DomainEvent {

	public OrderCancelled {
		if (orderId == null) {
			throw new DomainException("orderId is required");
		}
		if (customerId == null) {
			throw new DomainException("customerId is required");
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
		if (cancellationReason == null) {
			throw new DomainException("cancellationReason is required");
		}
		EventTimeValidator.validate(cancelledAt, "cancelledAt");
		EventTimeValidator.validate(occurredAt, "occurredAt");
	}
}
