package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

public class PaymentConfirmationResultPayloadConversionException extends RuntimeException {

	public PaymentConfirmationResultPayloadConversionException(String message) {
		super(message);
	}

	public PaymentConfirmationResultPayloadConversionException(String message, Throwable cause) {
		super(message, cause);
	}
}
