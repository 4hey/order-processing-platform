package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public class OutboxMessage {

	private final String id;
	private final String eventType;
	private final String aggregateType;
	private final String aggregateId;
	private final String payload;
	private final String exchange;
	private final String routingKey;
	private OutboxMessageStatus status;
	private final Instant occurredAt;
	private Instant processingStartedAt;
	private String processingToken;
	private Instant publishedAt;
	private final Instant createdAt;
	private int publishFailureCount;
	private String lastError;

	private OutboxMessage(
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
		validateRequired(id, "id");
		validateRequired(eventType, "eventType");
		validateRequired(aggregateType, "aggregateType");
		validateRequired(aggregateId, "aggregateId");
		validateRequired(payload, "payload");
		validateRequired(exchange, "exchange");
		validateRequired(routingKey, "routingKey");
		validateInstant(occurredAt, "occurredAt");
		validateInstant(createdAt, "createdAt");

		this.id = id;
		this.eventType = eventType;
		this.aggregateType = aggregateType;
		this.aggregateId = aggregateId;
		this.payload = payload;
		this.exchange = exchange;
		this.routingKey = routingKey;
		this.status = OutboxMessageStatus.PENDING;
		this.occurredAt = occurredAt;
		this.processingStartedAt = null;
		this.processingToken = null;
		this.publishedAt = null;
		this.createdAt = createdAt;
		this.publishFailureCount = 0;
		this.lastError = null;
	}

	private OutboxMessage(
			String id,
			String eventType,
			String aggregateType,
			String aggregateId,
			String payload,
			String exchange,
			String routingKey,
			OutboxMessageStatus status,
			Instant occurredAt,
			Instant processingStartedAt,
			String processingToken,
			Instant publishedAt,
			Instant createdAt,
			int publishFailureCount,
			String lastError
	) {
		validateRequired(id, "id");
		validateRequired(eventType, "eventType");
		validateRequired(aggregateType, "aggregateType");
		validateRequired(aggregateId, "aggregateId");
		validateRequired(payload, "payload");
		validateRequired(exchange, "exchange");
		validateRequired(routingKey, "routingKey");
		validateStatus(status);
		validateInstant(occurredAt, "occurredAt");
		validateInstant(createdAt, "createdAt");
		validatePublishFailureCount(publishFailureCount);
		validateMessageState(status, processingStartedAt, processingToken, publishedAt, publishFailureCount, lastError);

		this.id = id;
		this.eventType = eventType;
		this.aggregateType = aggregateType;
		this.aggregateId = aggregateId;
		this.payload = payload;
		this.exchange = exchange;
		this.routingKey = routingKey;
		this.status = status;
		this.occurredAt = occurredAt;
		this.processingStartedAt = processingStartedAt;
		this.processingToken = processingToken;
		this.publishedAt = publishedAt;
		this.createdAt = createdAt;
		this.publishFailureCount = publishFailureCount;
		this.lastError = lastError;
	}

	public static OutboxMessage pending(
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
		return new OutboxMessage(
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

	public static OutboxMessage reconstruct(
			String id,
			String eventType,
			String aggregateType,
			String aggregateId,
			String payload,
			String exchange,
			String routingKey,
			OutboxMessageStatus status,
			Instant occurredAt,
			Instant processingStartedAt,
			String processingToken,
			Instant publishedAt,
			Instant createdAt,
			int publishFailureCount,
			String lastError
	) {
		return new OutboxMessage(
				id,
				eventType,
				aggregateType,
				aggregateId,
				payload,
				exchange,
				routingKey,
				status,
				occurredAt,
				processingStartedAt,
				processingToken,
				publishedAt,
				createdAt,
				publishFailureCount,
				lastError
		);
	}

	public void startProcessing(Instant processingStartedAt, String processingToken) {
		validateInstant(processingStartedAt, "processingStartedAt");
		validateRequired(processingToken, "processingToken");
		requireStatus(OutboxMessageStatus.PENDING, "outbox message must be pending");

		this.status = OutboxMessageStatus.PROCESSING;
		this.processingStartedAt = processingStartedAt;
		this.processingToken = processingToken;
	}

	public void returnToPending() {
		requireStatus(OutboxMessageStatus.PROCESSING, "outbox message must be processing");

		this.status = OutboxMessageStatus.PENDING;
		this.processingStartedAt = null;
		this.processingToken = null;
	}

	public void markPublished(Instant publishedAt) {
		validateInstant(publishedAt, "publishedAt");
		requireStatus(OutboxMessageStatus.PROCESSING, "outbox message must be processing");

		this.status = OutboxMessageStatus.PUBLISHED;
		this.processingStartedAt = null;
		this.processingToken = null;
		this.publishedAt = publishedAt;
		this.lastError = null;
	}

	public void recordPublishFailure(String lastError) {
		validateRequired(lastError, "lastError");
		requireStatus(OutboxMessageStatus.PROCESSING, "outbox message must be processing");

		this.publishFailureCount++;
		this.lastError = lastError;
	}

	public void markFailed() {
		requireStatus(OutboxMessageStatus.PROCESSING, "outbox message must be processing");

		if (publishFailureCount < 1) {
			throw new ApplicationException("outbox message must have publish failure before failed");
		}
		if (lastError == null || lastError.isBlank()) {
			throw new ApplicationException("lastError is required for failed outbox message");
		}

		this.status = OutboxMessageStatus.FAILED;
		this.processingStartedAt = null;
		this.processingToken = null;
	}

	public String id() {
		return id;
	}

	public String eventType() {
		return eventType;
	}

	public String aggregateType() {
		return aggregateType;
	}

	public String aggregateId() {
		return aggregateId;
	}

	public String payload() {
		return payload;
	}

	public String exchange() {
		return exchange;
	}

	public String routingKey() {
		return routingKey;
	}

	public OutboxMessageStatus status() {
		return status;
	}

	public Instant occurredAt() {
		return occurredAt;
	}

	public Instant processingStartedAt() {
		return processingStartedAt;
	}

	public String processingToken() {
		return processingToken;
	}

	public Instant publishedAt() {
		return publishedAt;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public int publishFailureCount() {
		return publishFailureCount;
	}

	public String lastError() {
		return lastError;
	}

	private static void validateRequired(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new ApplicationException(name + " is required");
		}
	}

	private static void validateStatus(OutboxMessageStatus status) {
		if (status == null) {
			throw new ApplicationException("status is required");
		}
	}

	private static void validateInstant(Instant instant, String name) {
		if (instant == null) {
			throw new ApplicationException(name + " is required");
		}
	}

	private static void validatePublishFailureCount(int publishFailureCount) {
		if (publishFailureCount < 0) {
			throw new ApplicationException("publishFailureCount must be greater than or equal to 0");
		}
	}

	private static void validateMessageState(
			OutboxMessageStatus status,
			Instant processingStartedAt,
			String processingToken,
			Instant publishedAt,
			int publishFailureCount,
			String lastError
	) {
		if (status == OutboxMessageStatus.PROCESSING && processingStartedAt == null) {
			throw new ApplicationException("processingStartedAt is required for processing outbox message");
		}

		if (status == OutboxMessageStatus.PROCESSING && (processingToken == null || processingToken.isBlank())) {
			throw new ApplicationException("processingToken is required for processing outbox message");
		}

		if (status != OutboxMessageStatus.PROCESSING && processingStartedAt != null) {
			throw new ApplicationException("processingStartedAt is allowed only for processing outbox message");
		}

		if (status != OutboxMessageStatus.PROCESSING && processingToken != null) {
			throw new ApplicationException("processingToken is allowed only for processing outbox message");
		}

		if (status == OutboxMessageStatus.PUBLISHED && publishedAt == null) {
			throw new ApplicationException("publishedAt is required for published outbox message");
		}

		if (status != OutboxMessageStatus.PUBLISHED && publishedAt != null) {
			throw new ApplicationException("publishedAt is allowed only for published outbox message");
		}

		if (status == OutboxMessageStatus.FAILED && (lastError == null || lastError.isBlank())) {
			throw new ApplicationException("lastError is required for failed outbox message");
		}

		if (status == OutboxMessageStatus.FAILED && publishFailureCount < 1) {
			throw new ApplicationException("publishFailureCount is required for failed outbox message");
		}

		if (status == OutboxMessageStatus.PUBLISHED && lastError != null) {
			throw new ApplicationException("lastError is not allowed for published outbox message");
		}

		if (lastError != null && lastError.isBlank()) {
			throw new ApplicationException("lastError must not be blank");
		}

		if (publishFailureCount == 0 && lastError != null) {
			throw new ApplicationException("lastError is allowed only after publish failure");
		}

		if ((status == OutboxMessageStatus.PENDING || status == OutboxMessageStatus.PROCESSING)
				&& publishFailureCount > 0
				&& lastError == null) {
			throw new ApplicationException("lastError is required after publish failure");
		}
	}

	private void requireStatus(OutboxMessageStatus expectedStatus, String message) {
		if (status != expectedStatus) {
			throw new ApplicationException(message);
		}
	}
}
