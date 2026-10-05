package io.github._hey.order_processing_platform.ordering.application.inspection;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;

public class OrderInspectionView {

	private static final String ORDER_AGGREGATE_TYPE = "Order";
	private static final String OUTBOX_PUBLISH_FAILED_REASON =
			"outbox message publish failed after reaching max failure count";
	private static final String OUTBOX_PUBLISH_FAILED_SUGGESTED_ACTION =
			"Check RabbitMQ availability and OutboxPublisher logs";
	private static final String CONFLICTING_MESSAGE_SUGGESTED_ACTION =
			"Check the received message and current order status";
	private static final String INVALID_MESSAGE_SUGGESTED_ACTION =
			"Check payload, message type, required fields, and orderId";
	private static final String STUCK_ORDER_REASON =
			"order stayed in an intermediate status longer than the configured threshold";
	private static final String STUCK_ORDER_SUGGESTED_ACTION =
			"Check OutboxMessage, RabbitMQ queue, and result consumer status";

	private final String id;
	private final String orderId;
	private final String orderStatus;
	private final IssueType issueType;
	private final String issueKey;
	private final String issueReason;
	private final String eventType;
	private final String outboxMessageId;
	private final String messageId;
	private final String consumerName;
	private final Integer publishFailureCount;
	private final String lastError;
	private final Instant detectedAt;
	private final String suggestedAction;
	private final boolean resolved;
	private final Instant resolvedAt;

	private OrderInspectionView(
			String id,
			String orderId,
			String orderStatus,
			IssueType issueType,
			String issueKey,
			String issueReason,
			String eventType,
			String outboxMessageId,
			String messageId,
			String consumerName,
			Integer publishFailureCount,
			String lastError,
			Instant detectedAt,
			String suggestedAction,
			boolean resolved,
			Instant resolvedAt
	) {
		validateRequired(id, "id");
		validateIssueType(issueType);
		validateRequired(issueKey, "issueKey");
		validateRequired(issueReason, "issueReason");
		validateDetectedAt(detectedAt);
		validateResolvedAt(resolved, resolvedAt);

		this.id = id;
		this.orderId = orderId;
		this.orderStatus = orderStatus;
		this.issueType = issueType;
		this.issueKey = issueKey;
		this.issueReason = issueReason;
		this.eventType = eventType;
		this.outboxMessageId = outboxMessageId;
		this.messageId = messageId;
		this.consumerName = consumerName;
		this.publishFailureCount = publishFailureCount;
		this.lastError = lastError;
		this.detectedAt = detectedAt;
		this.suggestedAction = suggestedAction;
		this.resolved = resolved;
		this.resolvedAt = resolvedAt;
	}

	public static OrderInspectionView reconstruct(
			String id,
			String orderId,
			String orderStatus,
			IssueType issueType,
			String issueKey,
			String issueReason,
			String eventType,
			String outboxMessageId,
			String messageId,
			String consumerName,
			Integer publishFailureCount,
			String lastError,
			Instant detectedAt,
			String suggestedAction,
			boolean resolved,
			Instant resolvedAt
	) {
		return new OrderInspectionView(
				id,
				orderId,
				orderStatus,
				issueType,
				issueKey,
				issueReason,
				eventType,
				outboxMessageId,
				messageId,
				consumerName,
				publishFailureCount,
				lastError,
				detectedAt,
				suggestedAction,
				resolved,
				resolvedAt
		);
	}

	public static OrderInspectionView outboxPublishFailed(String id, OutboxMessage outboxMessage, Instant detectedAt) {
		validateOutboxMessage(outboxMessage);
		return new OrderInspectionView(
				id,
				outboxMessage.aggregateId(),
				null,
				IssueType.OUTBOX_PUBLISH_FAILED,
				outboxMessage.id(),
				OUTBOX_PUBLISH_FAILED_REASON,
				outboxMessage.eventType(),
				outboxMessage.id(),
				null,
				null,
				outboxMessage.publishFailureCount(),
				outboxMessage.lastError(),
				detectedAt,
				OUTBOX_PUBLISH_FAILED_SUGGESTED_ACTION,
				false,
				null
		);
	}

	public static OrderInspectionView conflictingMessage(
			String id,
			String orderId,
			String orderStatus,
			String eventType,
			String messageId,
			String consumerName,
			String issueReason,
			Instant detectedAt
	) {
		validateRequired(orderId, "orderId");
		validateRequired(orderStatus, "orderStatus");
		validateRequired(eventType, "eventType");
		validateRequired(messageId, "messageId");
		validateRequired(consumerName, "consumerName");
		return new OrderInspectionView(
				id,
				orderId,
				orderStatus,
				IssueType.CONFLICTING_MESSAGE,
				messageIssueKey(messageId, consumerName),
				issueReason,
				eventType,
				null,
				messageId,
				consumerName,
				null,
				null,
				detectedAt,
				CONFLICTING_MESSAGE_SUGGESTED_ACTION,
				false,
				null
		);
	}

	public static OrderInspectionView invalidMessage(
			String id,
			String orderId,
			String orderStatus,
			String eventType,
			String messageId,
			String consumerName,
			String issueReason,
			Instant detectedAt
	) {
		validateRequired(eventType, "eventType");
		validateRequired(messageId, "messageId");
		validateRequired(consumerName, "consumerName");
		return new OrderInspectionView(
				id,
				orderId,
				orderStatus,
				IssueType.INVALID_MESSAGE,
				messageIssueKey(messageId, consumerName),
				issueReason,
				eventType,
				null,
				messageId,
				consumerName,
				null,
				null,
				detectedAt,
				INVALID_MESSAGE_SUGGESTED_ACTION,
				false,
				null
		);
	}

	public static OrderInspectionView stuckOrder(
			String id,
			Order order,
			Instant detectedAt
	) {
		validateOrder(order);
		return new OrderInspectionView(
				id,
				order.orderId().value(),
				order.status().name(),
				IssueType.STUCK_ORDER,
				stuckOrderIssueKey(order.orderId().value(), order.status().name()),
				STUCK_ORDER_REASON,
				null,
				null,
				null,
				null,
				null,
				null,
				detectedAt,
				STUCK_ORDER_SUGGESTED_ACTION,
				false,
				null
		);
	}

	public OrderInspectionView resolved(Instant resolvedAt) {
		return new OrderInspectionView(
				id,
				orderId,
				orderStatus,
				issueType,
				issueKey,
				issueReason,
				eventType,
				outboxMessageId,
				messageId,
				consumerName,
				publishFailureCount,
				lastError,
				detectedAt,
				suggestedAction,
				true,
				resolvedAt
		);
	}

	public String id() {
		return id;
	}

	public String orderId() {
		return orderId;
	}

	public String orderStatus() {
		return orderStatus;
	}

	public IssueType issueType() {
		return issueType;
	}

	public String issueKey() {
		return issueKey;
	}

	public String issueReason() {
		return issueReason;
	}

	public String eventType() {
		return eventType;
	}

	public String outboxMessageId() {
		return outboxMessageId;
	}

	public String messageId() {
		return messageId;
	}

	public String consumerName() {
		return consumerName;
	}

	public Integer publishFailureCount() {
		return publishFailureCount;
	}

	public String lastError() {
		return lastError;
	}

	public Instant detectedAt() {
		return detectedAt;
	}

	public String suggestedAction() {
		return suggestedAction;
	}

	public boolean resolved() {
		return resolved;
	}

	public Instant resolvedAt() {
		return resolvedAt;
	}

	private static void validateOutboxMessage(OutboxMessage outboxMessage) {
		if (outboxMessage == null) {
			throw new ApplicationException("outboxMessage is required");
		}
		if (!ORDER_AGGREGATE_TYPE.equals(outboxMessage.aggregateType())) {
			throw new ApplicationException("outboxMessage aggregateType must be Order");
		}
	}

	private static void validateOrder(Order order) {
		if (order == null) {
			throw new ApplicationException("order is required");
		}
	}

	private static void validateRequired(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new ApplicationException(name + " is required");
		}
	}

	private static String messageIssueKey(String messageId, String consumerName) {
		return messageId + ":" + consumerName;
	}

	private static String stuckOrderIssueKey(String orderId, String orderStatus) {
		validateRequired(orderId, "orderId");
		validateRequired(orderStatus, "orderStatus");
		return orderId + ":" + orderStatus;
	}

	private static void validateIssueType(IssueType issueType) {
		if (issueType == null) {
			throw new ApplicationException("issueType is required");
		}
	}

	private static void validateDetectedAt(Instant detectedAt) {
		if (detectedAt == null) {
			throw new ApplicationException("detectedAt is required");
		}
	}

	private static void validateResolvedAt(boolean resolved, Instant resolvedAt) {
		if (resolved && resolvedAt == null) {
			throw new ApplicationException("resolvedAt is required for resolved inspection view");
		}
		if (!resolved && resolvedAt != null) {
			throw new ApplicationException("resolvedAt is allowed only for resolved inspection view");
		}
	}
}
