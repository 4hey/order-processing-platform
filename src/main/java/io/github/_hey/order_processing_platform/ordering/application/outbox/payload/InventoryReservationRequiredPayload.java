package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

import java.util.List;

public record InventoryReservationRequiredPayload(
		String messageId,
		String orderId,
		List<OrderLinePayload> orderLines,
		String occurredAt
) implements OutboxPayload {
}
