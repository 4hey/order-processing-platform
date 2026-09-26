package io.github._hey.order_processing_platform.ordering.application.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class ProcessedMessageTest {

	private static final Instant PROCESSED_AT = Instant.parse("2026-07-27T10:00:00Z");

	@Test
	void createsProcessedMessage() {
		ProcessedMessage processedMessage = ProcessedMessage.processed(
				"message-001",
				"consumer-001",
				"InventoryReservationSucceeded",
				"order-001",
				PROCESSED_AT
		);

		assertThat(processedMessage.messageId()).isEqualTo("message-001");
		assertThat(processedMessage.consumerName()).isEqualTo("consumer-001");
		assertThat(processedMessage.messageType()).isEqualTo("InventoryReservationSucceeded");
		assertThat(processedMessage.aggregateId()).isEqualTo("order-001");
		assertThat(processedMessage.processedAt()).isEqualTo(PROCESSED_AT);
	}

	@Test
	void allowsNullAggregateIdWhenAggregateCannotBeIdentified() {
		ProcessedMessage processedMessage = ProcessedMessage.processed(
				"message-001",
				"consumer-001",
				"InventoryReservationFailed",
				null,
				PROCESSED_AT
		);

		assertThat(processedMessage.aggregateId()).isNull();
	}

	@Test
	void equalityIsBasedOnMessageIdAndConsumerName() {
		ProcessedMessage processedMessage = ProcessedMessage.processed(
				"message-001",
				"consumer-001",
				"InventoryReservationSucceeded",
				"order-001",
				PROCESSED_AT
		);
		ProcessedMessage sameIdentity = ProcessedMessage.processed(
				"message-001",
				"consumer-001",
				"InventoryReservationFailed",
				"order-002",
				PROCESSED_AT.plusSeconds(1)
		);

		assertThat(processedMessage).isEqualTo(sameIdentity);
		assertThat(processedMessage).hasSameHashCodeAs(sameIdentity);
	}

	@Test
	void rejectsBlankMessageId() {
		assertThatThrownBy(() -> ProcessedMessage.processed(
				" ",
				"consumer-001",
				"InventoryReservationSucceeded",
				"order-001",
				PROCESSED_AT
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsBlankConsumerName() {
		assertThatThrownBy(() -> ProcessedMessage.processed(
				"message-001",
				" ",
				"InventoryReservationSucceeded",
				"order-001",
				PROCESSED_AT
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("consumerName is required");
	}

	@Test
	void rejectsBlankMessageType() {
		assertThatThrownBy(() -> ProcessedMessage.processed(
				"message-001",
				"consumer-001",
				" ",
				"order-001",
				PROCESSED_AT
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageType is required");
	}

	@Test
	void rejectsNullProcessedAt() {
		assertThatThrownBy(() -> ProcessedMessage.processed(
				"message-001",
				"consumer-001",
				"InventoryReservationSucceeded",
				"order-001",
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("processedAt is required");
	}
}
