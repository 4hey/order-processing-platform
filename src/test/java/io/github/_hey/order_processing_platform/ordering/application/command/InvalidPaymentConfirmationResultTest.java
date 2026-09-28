package io.github._hey.order_processing_platform.ordering.application.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class InvalidPaymentConfirmationResultTest {

	@Test
	void createsInvalidPaymentConfirmationResult() {
		InvalidPaymentConfirmationResult command = new InvalidPaymentConfirmationResult(
				"message-001",
				"order-001",
				"PaymentConfirmationSucceeded",
				"orderId is required"
		);

		assertThat(command.messageId()).isEqualTo("message-001");
		assertThat(command.orderId()).isEqualTo("order-001");
		assertThat(command.messageType()).isEqualTo("PaymentConfirmationSucceeded");
		assertThat(command.issueReason()).isEqualTo("orderId is required");
	}

	@Test
	void allowsNullOrderId() {
		InvalidPaymentConfirmationResult command = new InvalidPaymentConfirmationResult(
				"message-001",
				null,
				"PaymentConfirmationSucceeded",
				"orderId is required"
		);

		assertThat(command.orderId()).isNull();
	}

	@Test
	void usesUnknownMessageTypeWhenMessageTypeIsNull() {
		InvalidPaymentConfirmationResult command = new InvalidPaymentConfirmationResult(
				"message-001",
				"order-001",
				null,
				"unknown payment confirmation result routing key"
		);

		assertThat(command.messageType()).isEqualTo("UNKNOWN_PAYMENT_CONFIRMATION_RESULT");
	}

	@Test
	void usesUnknownMessageTypeWhenMessageTypeIsBlank() {
		InvalidPaymentConfirmationResult command = new InvalidPaymentConfirmationResult(
				"message-001",
				"order-001",
				" ",
				"unknown payment confirmation result routing key"
		);

		assertThat(command.messageType()).isEqualTo("UNKNOWN_PAYMENT_CONFIRMATION_RESULT");
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new InvalidPaymentConfirmationResult(
				null,
				"order-001",
				"PaymentConfirmationSucceeded",
				"orderId is required"
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullIssueReason() {
		assertThatThrownBy(() -> new InvalidPaymentConfirmationResult(
				"message-001",
				"order-001",
				"PaymentConfirmationSucceeded",
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("issueReason is required");
	}
}
