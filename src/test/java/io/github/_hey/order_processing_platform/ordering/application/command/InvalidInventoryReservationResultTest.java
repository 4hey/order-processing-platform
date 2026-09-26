package io.github._hey.order_processing_platform.ordering.application.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class InvalidInventoryReservationResultTest {

	@Test
	void createsInvalidInventoryReservationResult() {
		InvalidInventoryReservationResult command = new InvalidInventoryReservationResult(
				"message-001",
				"order-001",
				"InventoryReservationSucceeded",
				"orderId is required"
		);

		assertThat(command.messageId()).isEqualTo("message-001");
		assertThat(command.orderId()).isEqualTo("order-001");
		assertThat(command.messageType()).isEqualTo("InventoryReservationSucceeded");
		assertThat(command.issueReason()).isEqualTo("orderId is required");
	}

	@Test
	void allowsNullOrderId() {
		InvalidInventoryReservationResult command = new InvalidInventoryReservationResult(
				"message-001",
				null,
				"InventoryReservationSucceeded",
				"orderId is required"
		);

		assertThat(command.orderId()).isNull();
	}

	@Test
	void usesUnknownMessageTypeWhenMessageTypeIsNull() {
		InvalidInventoryReservationResult command = new InvalidInventoryReservationResult(
				"message-001",
				"order-001",
				null,
				"unknown inventory reservation result routing key"
		);

		assertThat(command.messageType()).isEqualTo("UNKNOWN_INVENTORY_RESERVATION_RESULT");
	}

	@Test
	void usesUnknownMessageTypeWhenMessageTypeIsBlank() {
		InvalidInventoryReservationResult command = new InvalidInventoryReservationResult(
				"message-001",
				"order-001",
				" ",
				"unknown inventory reservation result routing key"
		);

		assertThat(command.messageType()).isEqualTo("UNKNOWN_INVENTORY_RESERVATION_RESULT");
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new InvalidInventoryReservationResult(
				null,
				"order-001",
				"InventoryReservationSucceeded",
				"orderId is required"
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullIssueReason() {
		assertThatThrownBy(() -> new InvalidInventoryReservationResult(
				"message-001",
				"order-001",
				"InventoryReservationSucceeded",
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("issueReason is required");
	}
}
