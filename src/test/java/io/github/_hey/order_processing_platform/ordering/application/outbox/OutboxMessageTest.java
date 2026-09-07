package io.github._hey.order_processing_platform.ordering.application.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class OutboxMessageTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PUBLISHED_AT = Instant.parse("2026-07-27T10:02:00Z");

	@Test
	void createsPendingOutboxMessage() {
		OutboxMessage message = outboxMessage();

		assertThat(message.id()).isEqualTo("message-001");
		assertThat(message.eventType()).isEqualTo("InventoryReservationRequired");
		assertThat(message.aggregateType()).isEqualTo("Order");
		assertThat(message.aggregateId()).isEqualTo("order-001");
		assertThat(message.payload()).isEqualTo("{\"orderId\":\"order-001\"}");
		assertThat(message.exchange()).isEqualTo("ordering.events");
		assertThat(message.routingKey()).isEqualTo("inventory.reservation.required");
		assertThat(message.status()).isEqualTo(OutboxMessageStatus.PENDING);
		assertThat(message.occurredAt()).isEqualTo(OCCURRED_AT);
		assertThat(message.publishedAt()).isNull();
		assertThat(message.createdAt()).isEqualTo(CREATED_AT);
		assertThat(message.publishFailureCount()).isZero();
		assertThat(message.lastError()).isNull();
	}

	@Test
	void reconstructsOutboxMessage() {
		OutboxMessage message = OutboxMessage.reconstruct(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.PUBLISHED,
				OCCURRED_AT,
				PUBLISHED_AT,
				CREATED_AT,
				1,
				null
		);

		assertThat(message.id()).isEqualTo("message-001");
		assertThat(message.status()).isEqualTo(OutboxMessageStatus.PUBLISHED);
		assertThat(message.publishedAt()).isEqualTo(PUBLISHED_AT);
		assertThat(message.publishFailureCount()).isEqualTo(1);
		assertThat(message.lastError()).isNull();
	}

	@Test
	void rejectsPublishedMessageWithoutPublishedAtWhenReconstructing() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.PUBLISHED, null, 1, null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("publishedAt is required for published outbox message");
	}

	@Test
	void rejectsUnpublishedMessageWithPublishedAtWhenReconstructing() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.PENDING, PUBLISHED_AT, 1, "previous error"))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("publishedAt is allowed only for published outbox message");
	}

	@Test
	void rejectsFailedMessageWithoutLastErrorWhenReconstructing() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.FAILED, null, 1, null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("lastError is required for failed outbox message");
	}

	@Test
	void rejectsPublishedMessageWithLastErrorWhenReconstructing() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.PUBLISHED, PUBLISHED_AT, 1, "previous error"))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("lastError is not allowed for published outbox message");
	}

	@Test
	void rejectsBlankLastErrorWhenReconstructing() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.PENDING, null, 1, " "))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("lastError must not be blank");
	}

	@Test
	void rejectsLastErrorWithoutPublishFailureCountWhenReconstructing() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.PENDING, null, 0, "previous error"))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("lastError is allowed only after publish failure");
	}

	@Test
	void rejectsPublishFailureCountWithoutLastErrorWhenReconstructingPendingMessage() {
		assertThatThrownBy(() -> reconstructOutboxMessage(OutboxMessageStatus.PENDING, null, 1, null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("lastError is required after publish failure");
	}

	@Test
	void marksPendingOutboxMessageAsPublished() {
		OutboxMessage message = outboxMessage();

		message.markPublished(PUBLISHED_AT);

		assertThat(message.status()).isEqualTo(OutboxMessageStatus.PUBLISHED);
		assertThat(message.publishedAt()).isEqualTo(PUBLISHED_AT);
		assertThat(message.lastError()).isNull();
	}

	@Test
	void recordsPublishFailureAndKeepsMessagePending() {
		OutboxMessage message = outboxMessage();

		message.recordPublishFailure("rabbitmq unavailable");

		assertThat(message.status()).isEqualTo(OutboxMessageStatus.PENDING);
		assertThat(message.publishFailureCount()).isEqualTo(1);
		assertThat(message.lastError()).isEqualTo("rabbitmq unavailable");
	}

	@Test
	void marksPendingOutboxMessageAsFailedAfterPublishFailure() {
		OutboxMessage message = OutboxMessage.reconstruct(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.PENDING,
				OCCURRED_AT,
				null,
				CREATED_AT,
				2,
				"previous error"
		);

		message.markFailed();

		assertThat(message.status()).isEqualTo(OutboxMessageStatus.FAILED);
		assertThat(message.publishFailureCount()).isEqualTo(2);
		assertThat(message.lastError()).isEqualTo("previous error");
	}

	@Test
	void rejectsMarkFailedBeforePublishFailure() {
		OutboxMessage message = outboxMessage();

		assertThatThrownBy(message::markFailed)
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outbox message must have publish failure before failed");
	}

	@Test
	void rejectsNullId() {
		assertThatThrownBy(() -> outboxMessage(null, "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("id is required");
	}

	@Test
	void rejectsBlankId() {
		assertThatThrownBy(() -> outboxMessage(" ", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("id is required");
	}

	@Test
	void rejectsNullEventType() {
		assertThatThrownBy(() -> outboxMessage("message-001", null, "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("eventType is required");
	}

	@Test
	void rejectsBlankEventType() {
		assertThatThrownBy(() -> outboxMessage("message-001", " ", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("eventType is required");
	}

	@Test
	void rejectsNullAggregateType() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", null, "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("aggregateType is required");
	}

	@Test
	void rejectsBlankAggregateType() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", " ", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("aggregateType is required");
	}

	@Test
	void rejectsNullAggregateId() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", null,
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("aggregateId is required");
	}

	@Test
	void rejectsBlankAggregateId() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", " ",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("aggregateId is required");
	}

	@Test
	void rejectsNullPayload() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				null, "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("payload is required");
	}

	@Test
	void rejectsBlankPayload() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				" ", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("payload is required");
	}

	@Test
	void rejectsNullExchange() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", null, "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("exchange is required");
	}

	@Test
	void rejectsBlankExchange() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", " ", "inventory.reservation.required",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("exchange is required");
	}

	@Test
	void rejectsNullRoutingKey() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", null,
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("routingKey is required");
	}

	@Test
	void rejectsBlankRoutingKey() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", " ",
				OCCURRED_AT, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("routingKey is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				null, CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("occurredAt is required");
	}

	@Test
	void rejectsNullCreatedAt() {
		assertThatThrownBy(() -> outboxMessage("message-001", "InventoryReservationRequired", "Order", "order-001",
				"{\"orderId\":\"order-001\"}", "ordering.events", "inventory.reservation.required",
				OCCURRED_AT, null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("createdAt is required");
	}

	private static OutboxMessage outboxMessage() {
		return outboxMessage(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OCCURRED_AT,
				CREATED_AT
		);
	}

	private static OutboxMessage outboxMessage(
			String id,
			String eventType,
			String aggregateType,
			String aggregateId,
			String payload,
			String exchange,
			String routingKey,
			Instant occurredAt,
			Instant createdAt
	) {
		return OutboxMessage.pending(
				id,
				eventType,
				aggregateType,
				aggregateId,
				payload,
				exchange,
				routingKey,
				occurredAt,
				createdAt
		);
	}

	private static OutboxMessage reconstructOutboxMessage(
			OutboxMessageStatus status,
			Instant publishedAt,
			int publishFailureCount,
			String lastError
	) {
		return OutboxMessage.reconstruct(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				status,
				OCCURRED_AT,
				publishedAt,
				CREATED_AT,
				publishFailureCount,
				lastError
		);
	}
}
