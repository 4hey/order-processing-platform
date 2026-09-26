package io.github._hey.order_processing_platform.ordering.application.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class InventoryReservationFailedTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");

	@Test
	void createsInventoryReservationFailed() {
		InventoryReservationFailed command = new InventoryReservationFailed(
				"message-001",
				"order-001",
				"SHORTAGE",
				OCCURRED_AT
		);

		assertThat(command.messageId()).isEqualTo("message-001");
		assertThat(command.orderId()).isEqualTo("order-001");
		assertThat(command.failureReason()).isEqualTo("SHORTAGE");
		assertThat(command.occurredAt()).isEqualTo(OCCURRED_AT);
		assertThat(command.messageType()).isEqualTo("InventoryReservationFailed");
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new InventoryReservationFailed(null, "order-001", "SHORTAGE", OCCURRED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new InventoryReservationFailed("message-001", null, "SHORTAGE", OCCURRED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullFailureReason() {
		assertThatThrownBy(() -> new InventoryReservationFailed("message-001", "order-001", null, OCCURRED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("failureReason is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new InventoryReservationFailed("message-001", "order-001", "SHORTAGE", null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("occurredAt is required");
	}
}
