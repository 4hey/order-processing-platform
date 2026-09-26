package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

public record InventoryReservationResultPayload(
		String messageId,
		String orderId,
		String failureReason,
		String occurredAt
) {
}
