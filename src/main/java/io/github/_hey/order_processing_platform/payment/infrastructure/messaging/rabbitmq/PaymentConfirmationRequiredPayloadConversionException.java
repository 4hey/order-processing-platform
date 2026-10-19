package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

public class PaymentConfirmationRequiredPayloadConversionException extends RuntimeException {

	public PaymentConfirmationRequiredPayloadConversionException(String message) {
		super(message);
	}

	public PaymentConfirmationRequiredPayloadConversionException(String message, Throwable cause) {
		super(message, cause);
	}
}
