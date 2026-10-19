package io.github._hey.order_processing_platform.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class InventoryReservationResultTest {

	@Test
	void createsResult() {
		Instant occurredAt = Instant.parse("2026-07-27T10:01:00Z");

		InventoryReservationResult result = new InventoryReservationResult(
				"message-001",
				"order-001",
				true,
				occurredAt
		);

		assertThat(result.messageId()).isEqualTo("message-001");
		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.succeeded()).isTrue();
		assertThat(result.occurredAt()).isEqualTo(occurredAt);
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new InventoryReservationResult(null, "order-001", true, Instant.EPOCH))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new InventoryReservationResult("message-001", null, true, Instant.EPOCH))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new InventoryReservationResult("message-001", "order-001", true, null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("occurredAt is required");
	}
}
