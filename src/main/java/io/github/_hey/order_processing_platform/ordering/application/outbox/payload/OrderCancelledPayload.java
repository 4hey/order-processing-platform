package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

import java.util.List;

public record OrderCancelledPayload(
		String messageId,
		String orderId,
		String customerId,
		List<OrderLinePayload> orderLines,
		String cancellationReason,
		String cancelledAt,
		String occurredAt
) implements OutboxPayload {
}
