package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

public class NotificationPayloadConversionException extends RuntimeException {

	public NotificationPayloadConversionException(String message) {
		super(message);
	}

	public NotificationPayloadConversionException(String message, Throwable cause) {
		super(message, cause);
	}
}
