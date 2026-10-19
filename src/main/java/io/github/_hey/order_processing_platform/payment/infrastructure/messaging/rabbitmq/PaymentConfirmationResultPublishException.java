package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

public class PaymentConfirmationResultPublishException extends RuntimeException {

	public PaymentConfirmationResultPublishException(String message, Throwable cause) {
		super(message, cause);
	}
}
