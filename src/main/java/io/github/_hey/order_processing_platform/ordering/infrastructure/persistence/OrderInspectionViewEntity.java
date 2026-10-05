package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_inspection_views")
class OrderInspectionViewEntity {

	@Id
	@Column(name = "id", length = 100)
	private String id;

	@Column(name = "order_id", length = 100)
	private String orderId;

	@Column(name = "order_status", length = 50)
	private String orderStatus;

	@Column(name = "issue_type", nullable = false, length = 100)
	private String issueType;

	@Column(name = "issue_key", nullable = false, length = 255)
	private String issueKey;

	@Column(name = "issue_reason", nullable = false)
	private String issueReason;

	@Column(name = "event_type", length = 100)
	private String eventType;

	@Column(name = "outbox_message_id", length = 100)
	private String outboxMessageId;

	@Column(name = "message_id", length = 100)
	private String messageId;

	@Column(name = "consumer_name", length = 100)
	private String consumerName;

	@Column(name = "publish_failure_count")
	private Integer publishFailureCount;

	@Column(name = "last_error")
	private String lastError;

	@Column(name = "detected_at", nullable = false)
	private Instant detectedAt;

	@Column(name = "suggested_action")
	private String suggestedAction;

	@Column(name = "resolved", nullable = false)
	private boolean resolved;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	protected OrderInspectionViewEntity() {
	}

	private OrderInspectionViewEntity(OrderInspectionView inspectionView) {
		this.id = inspectionView.id();
		this.orderId = inspectionView.orderId();
		this.orderStatus = inspectionView.orderStatus();
		this.issueType = inspectionView.issueType().name();
		this.issueKey = inspectionView.issueKey();
		this.issueReason = inspectionView.issueReason();
		this.eventType = inspectionView.eventType();
		this.outboxMessageId = inspectionView.outboxMessageId();
		this.messageId = inspectionView.messageId();
		this.consumerName = inspectionView.consumerName();
		this.publishFailureCount = inspectionView.publishFailureCount();
		this.lastError = inspectionView.lastError();
		this.detectedAt = inspectionView.detectedAt();
		this.suggestedAction = inspectionView.suggestedAction();
		this.resolved = inspectionView.resolved();
		this.resolvedAt = inspectionView.resolvedAt();
	}

	static OrderInspectionViewEntity from(OrderInspectionView inspectionView) {
		return new OrderInspectionViewEntity(inspectionView);
	}

	void updateFrom(OrderInspectionView inspectionView) {
		this.resolved = inspectionView.resolved();
		this.resolvedAt = inspectionView.resolvedAt();
	}

	OrderInspectionView toInspectionView() {
		return OrderInspectionView.reconstruct(
				id,
				orderId,
				orderStatus,
				IssueType.valueOf(issueType),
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
}
