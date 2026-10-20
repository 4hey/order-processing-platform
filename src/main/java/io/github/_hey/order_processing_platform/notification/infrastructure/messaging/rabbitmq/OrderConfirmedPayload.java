package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import io.github._hey.order_processing_platform.notification.application.NotificationType;

record OrderConfirmedPayload(
		String messageId,
		String orderId,
		String customerId,
		String confirmedAt,
		String occurredAt
) implements NotificationPayload {

	@Override
	public NotificationType notificationType() {
		return NotificationType.ORDER_CONFIRMED;
	}
}
