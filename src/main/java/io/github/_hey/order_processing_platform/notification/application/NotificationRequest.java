package io.github._hey.order_processing_platform.notification.application;

import java.util.Objects;

public record NotificationRequest(
		String messageId,
		String orderId,
		String customerId,
		NotificationType notificationType
) {

	public NotificationRequest {
		Objects.requireNonNull(messageId, "messageId is required");
		Objects.requireNonNull(orderId, "orderId is required");
		Objects.requireNonNull(customerId, "customerId is required");
		Objects.requireNonNull(notificationType, "notificationType is required");
	}
}
