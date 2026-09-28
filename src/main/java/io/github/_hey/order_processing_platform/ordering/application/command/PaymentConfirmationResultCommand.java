package io.github._hey.order_processing_platform.ordering.application.command;

public sealed interface PaymentConfirmationResultCommand
		permits PaymentConfirmationSucceeded, PaymentConfirmationFailed, InvalidPaymentConfirmationResult {

	String messageId();

	String orderId();

	String messageType();
}
