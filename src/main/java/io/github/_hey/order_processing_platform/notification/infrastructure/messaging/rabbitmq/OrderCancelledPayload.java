package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import java.util.List;

import io.github._hey.order_processing_platform.notification.application.NotificationType;

record OrderCancelledPayload(
		String messageId,
		String orderId,
		String customerId,
		List<OrderLinePayload> orderLines,
		String cancellationReason,
		String cancelledAt,
		String occurredAt
) implements NotificationPayload {

	@Override
	public NotificationType notificationType() {
		return NotificationType.ORDER_CANCELLED;
	}

	record OrderLinePayload(String productId, int quantity) {
	}
}
