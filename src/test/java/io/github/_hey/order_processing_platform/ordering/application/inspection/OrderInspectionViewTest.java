package io.github._hey.order_processing_platform.ordering.application.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;

class OrderInspectionViewTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant DETECTED_AT = Instant.parse("2026-07-27T10:02:00Z");

	@Test
	void createsOutboxPublishFailedInspectionView() {
		OutboxMessage outboxMessage = failedOutboxMessage();

		OrderInspectionView inspectionView = OrderInspectionView.outboxPublishFailed(
				"inspection-001",
				outboxMessage,
				DETECTED_AT
		);

		assertThat(inspectionView.id()).isEqualTo("inspection-001");
		assertThat(inspectionView.orderId()).isEqualTo("order-001");
		assertThat(inspectionView.orderStatus()).isNull();
		assertThat(inspectionView.issueType()).isEqualTo(IssueType.OUTBOX_PUBLISH_FAILED);
		assertThat(inspectionView.issueKey()).isEqualTo("outbox-message-001");
		assertThat(inspectionView.issueReason())
				.isEqualTo("outbox message publish failed after reaching max failure count");
		assertThat(inspectionView.eventType()).isEqualTo("InventoryReservationRequired");
		assertThat(inspectionView.outboxMessageId()).isEqualTo("outbox-message-001");
		assertThat(inspectionView.messageId()).isNull();
		assertThat(inspectionView.consumerName()).isNull();
		assertThat(inspectionView.publishFailureCount()).isEqualTo(3);
		assertThat(inspectionView.lastError()).isEqualTo("rabbitmq unavailable");
		assertThat(inspectionView.detectedAt()).isEqualTo(DETECTED_AT);
		assertThat(inspectionView.suggestedAction()).isEqualTo("Check RabbitMQ availability and OutboxPublisher logs");
		assertThat(inspectionView.resolved()).isFalse();
		assertThat(inspectionView.resolvedAt()).isNull();
	}

	@Test
	void rejectsNullOutboxMessage() {
		assertThatThrownBy(() -> OrderInspectionView.outboxPublishFailed("inspection-001", null, DETECTED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessage is required");
	}

	@Test
	void rejectsOutboxMessageWithoutOrderAggregateType() {
		assertThatThrownBy(() -> OrderInspectionView.outboxPublishFailed(
				"inspection-001",
				failedOutboxMessageWithAggregateType("Inventory"),
				DETECTED_AT
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessage aggregateType must be Order");
	}

	@Test
	void rejectsNullDetectedAt() {
		assertThatThrownBy(() -> OrderInspectionView.outboxPublishFailed("inspection-001", failedOutboxMessage(), null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("detectedAt is required");
	}

	@Test
	void rejectsBlankId() {
		assertThatThrownBy(() -> OrderInspectionView.outboxPublishFailed(" ", failedOutboxMessage(), DETECTED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("id is required");
	}

	@Test
	void createsConflictingMessageInspectionView() {
		OrderInspectionView inspectionView = OrderInspectionView.conflictingMessage(
				"inspection-001",
				"order-001",
				"CANCELLED",
				"InventoryReservationSucceeded",
				"inventory-result-001",
				"ordering.inventory-reservation-result-handler",
				"order must be awaiting inventory reservation",
				DETECTED_AT
		);

		assertThat(inspectionView.id()).isEqualTo("inspection-001");
		assertThat(inspectionView.orderId()).isEqualTo("order-001");
		assertThat(inspectionView.orderStatus()).isEqualTo("CANCELLED");
		assertThat(inspectionView.issueType()).isEqualTo(IssueType.CONFLICTING_MESSAGE);
		assertThat(inspectionView.issueKey())
				.isEqualTo("inventory-result-001:ordering.inventory-reservation-result-handler");
		assertThat(inspectionView.issueReason()).isEqualTo("order must be awaiting inventory reservation");
		assertThat(inspectionView.eventType()).isEqualTo("InventoryReservationSucceeded");
		assertThat(inspectionView.messageId()).isEqualTo("inventory-result-001");
		assertThat(inspectionView.consumerName()).isEqualTo("ordering.inventory-reservation-result-handler");
		assertThat(inspectionView.detectedAt()).isEqualTo(DETECTED_AT);
		assertThat(inspectionView.suggestedAction()).isEqualTo("Check the received message and current order status");
		assertThat(inspectionView.resolved()).isFalse();
		assertThat(inspectionView.resolvedAt()).isNull();
	}

	@Test
	void createsInvalidMessageInspectionView() {
		OrderInspectionView inspectionView = OrderInspectionView.invalidMessage(
				"inspection-001",
				null,
				null,
				"InventoryReservationFailed",
				"inventory-result-001",
				"ordering.inventory-reservation-result-handler",
				"orderId is required",
				DETECTED_AT
		);

		assertThat(inspectionView.id()).isEqualTo("inspection-001");
		assertThat(inspectionView.orderId()).isNull();
		assertThat(inspectionView.orderStatus()).isNull();
		assertThat(inspectionView.issueType()).isEqualTo(IssueType.INVALID_MESSAGE);
		assertThat(inspectionView.issueKey())
				.isEqualTo("inventory-result-001:ordering.inventory-reservation-result-handler");
		assertThat(inspectionView.issueReason()).isEqualTo("orderId is required");
		assertThat(inspectionView.eventType()).isEqualTo("InventoryReservationFailed");
		assertThat(inspectionView.messageId()).isEqualTo("inventory-result-001");
		assertThat(inspectionView.consumerName()).isEqualTo("ordering.inventory-reservation-result-handler");
		assertThat(inspectionView.detectedAt()).isEqualTo(DETECTED_AT);
		assertThat(inspectionView.suggestedAction())
				.isEqualTo("Check payload, message type, required fields, and orderId");
		assertThat(inspectionView.resolved()).isFalse();
		assertThat(inspectionView.resolvedAt()).isNull();
	}

	private static OutboxMessage failedOutboxMessage() {
		return failedOutboxMessageWithAggregateType("Order");
	}

	private static OutboxMessage failedOutboxMessageWithAggregateType(String aggregateType) {
		return OutboxMessage.reconstruct(
				"outbox-message-001",
				"InventoryReservationRequired",
				aggregateType,
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.FAILED,
				OCCURRED_AT,
				null,
				CREATED_AT,
				3,
				"rabbitmq unavailable"
		);
	}
}
