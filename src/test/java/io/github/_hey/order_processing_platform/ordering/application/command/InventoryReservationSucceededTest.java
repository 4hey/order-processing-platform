package io.github._hey.order_processing_platform.ordering.application.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class InventoryReservationSucceededTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");

	@Test
	void createsInventoryReservationSucceeded() {
		InventoryReservationSucceeded command = new InventoryReservationSucceeded(
				"message-001",
				"order-001",
				OCCURRED_AT
		);

		assertThat(command.messageId()).isEqualTo("message-001");
		assertThat(command.orderId()).isEqualTo("order-001");
		assertThat(command.occurredAt()).isEqualTo(OCCURRED_AT);
		assertThat(command.messageType()).isEqualTo("InventoryReservationSucceeded");
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new InventoryReservationSucceeded(null, "order-001", OCCURRED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new InventoryReservationSucceeded("message-001", null, OCCURRED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new InventoryReservationSucceeded("message-001", "order-001", null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("occurredAt is required");
	}
}
