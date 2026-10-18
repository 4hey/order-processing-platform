package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import java.util.List;

record InventoryReservationRequiredPayload(
		String messageId,
		String orderId,
		List<InventoryReservationRequiredOrderLinePayload> orderLines,
		String occurredAt
) {
}
