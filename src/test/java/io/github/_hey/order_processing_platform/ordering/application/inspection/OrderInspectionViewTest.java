package io.github._hey.order_processing_platform.ordering.application.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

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

	@Test
	void createsStuckOrderInspectionView() {
		OrderInspectionView inspectionView = OrderInspectionView.stuckOrder(
				"inspection-001",
				order("order-001", OrderStatus.AWAITING_PAYMENT_CONFIRMATION),
				DETECTED_AT
		);

		assertThat(inspectionView.id()).isEqualTo("inspection-001");
		assertThat(inspectionView.orderId()).isEqualTo("order-001");
		assertThat(inspectionView.orderStatus()).isEqualTo("AWAITING_PAYMENT_CONFIRMATION");
		assertThat(inspectionView.issueType()).isEqualTo(IssueType.STUCK_ORDER);
		assertThat(inspectionView.issueKey()).isEqualTo("order-001:AWAITING_PAYMENT_CONFIRMATION");
		assertThat(inspectionView.issueReason())
				.isEqualTo("order stayed in an intermediate status longer than the configured threshold");
		assertThat(inspectionView.suggestedAction())
				.isEqualTo("Check OutboxMessage, RabbitMQ queue, and result consumer status");
		assertThat(inspectionView.resolved()).isFalse();
		assertThat(inspectionView.resolvedAt()).isNull();
	}

	@Test
	void resolvesInspectionView() {
		Instant resolvedAt = Instant.parse("2026-07-27T10:03:00Z");
		OrderInspectionView inspectionView = OrderInspectionView.stuckOrder(
				"inspection-001",
				order("order-001", OrderStatus.AWAITING_PAYMENT_CONFIRMATION),
				DETECTED_AT
		);

		OrderInspectionView resolved = inspectionView.resolved(resolvedAt);

		assertThat(resolved.id()).isEqualTo("inspection-001");
		assertThat(resolved.issueType()).isEqualTo(IssueType.STUCK_ORDER);
		assertThat(resolved.issueKey()).isEqualTo("order-001:AWAITING_PAYMENT_CONFIRMATION");
		assertThat(resolved.detectedAt()).isEqualTo(DETECTED_AT);
		assertThat(resolved.resolved()).isTrue();
		assertThat(resolved.resolvedAt()).isEqualTo(resolvedAt);
	}

	private static OutboxMessage failedOutboxMessage() {
		return failedOutboxMessageWithAggregateType("Order");
	}

	private static Order order(String orderId, OrderStatus status) {
		return Order.reconstruct(
				OrderId.of(orderId),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				status,
				null,
				CREATED_AT,
				CREATED_AT,
				null,
				null
		);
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
				null,
				null,
				CREATED_AT,
				3,
				"rabbitmq unavailable"
		);
	}
}
