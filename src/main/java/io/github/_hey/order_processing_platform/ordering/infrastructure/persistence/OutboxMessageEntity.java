package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "outbox_messages")
class OutboxMessageEntity {

	@Id
	@Column(name = "id", length = 100)
	private String id;

	@Column(name = "event_type", nullable = false, length = 100)
	private String eventType;

	@Column(name = "aggregate_type", nullable = false, length = 100)
	private String aggregateType;

	@Column(name = "aggregate_id", nullable = false, length = 100)
	private String aggregateId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "payload", nullable = false, columnDefinition = "jsonb")
	private String payload;

	@Column(name = "exchange", nullable = false, length = 100)
	private String exchange;

	@Column(name = "routing_key", nullable = false)
	private String routingKey;

	@Column(name = "status", nullable = false, length = 50)
	private String status;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Column(name = "processing_started_at")
	private Instant processingStartedAt;

	@Column(name = "processing_token", length = 100)
	private String processingToken;

	@Column(name = "published_at")
	private Instant publishedAt;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "publish_failure_count", nullable = false)
	private int publishFailureCount;

	@Column(name = "last_error")
	private String lastError;

	protected OutboxMessageEntity() {
	}

	private OutboxMessageEntity(OutboxMessage message) {
		this.id = message.id();
		this.eventType = message.eventType();
		this.aggregateType = message.aggregateType();
		this.aggregateId = message.aggregateId();
		this.payload = message.payload();
		this.exchange = message.exchange();
		this.routingKey = message.routingKey();
		this.status = message.status().name();
		this.occurredAt = message.occurredAt();
		this.processingStartedAt = message.processingStartedAt();
		this.processingToken = message.processingToken();
		this.publishedAt = message.publishedAt();
		this.createdAt = message.createdAt();
		this.publishFailureCount = message.publishFailureCount();
		this.lastError = message.lastError();
	}

	static OutboxMessageEntity from(OutboxMessage message) {
		return new OutboxMessageEntity(message);
	}

	void updateFrom(OutboxMessage message) {
		this.status = message.status().name();
		this.processingStartedAt = message.processingStartedAt();
		this.processingToken = message.processingToken();
		this.publishedAt = message.publishedAt();
		this.publishFailureCount = message.publishFailureCount();
		this.lastError = message.lastError();
	}

	OutboxMessage toMessage() {
		return OutboxMessage.reconstruct(
				id,
				eventType,
				aggregateType,
				aggregateId,
				payload,
				exchange,
				routingKey,
				OutboxMessageStatus.valueOf(status),
				occurredAt,
				processingStartedAt,
				processingToken,
				publishedAt,
				createdAt,
				publishFailureCount,
				lastError
		);
	}
}
