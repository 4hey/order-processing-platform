package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import io.github._hey.order_processing_platform.notification.application.NotificationType;

interface NotificationPayload {

	String messageId();

	String orderId();

	String customerId();

	NotificationType notificationType();
}
