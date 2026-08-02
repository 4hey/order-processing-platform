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
	private Instant publishedAt;
	private final Instant createdAt;
	private int retryCount;
	private String lastError;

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
			Instant publishedAt,
			Instant createdAt,
			int retryCount,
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
		validateRetryCount(retryCount);

		this.id = id;
		this.eventType = eventType;
		this.aggregateType = aggregateType;
		this.aggregateId = aggregateId;
		this.payload = payload;
		this.exchange = exchange;
		this.routingKey = routingKey;
		this.status = status;
		this.occurredAt = occurredAt;
		this.publishedAt = publishedAt;
		this.createdAt = createdAt;
		this.retryCount = retryCount;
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
				OutboxMessageStatus.PENDING,
				occurredAt,
				null,
				createdAt,
				0,
				null
		);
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

	public Instant publishedAt() {
		return publishedAt;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public int retryCount() {
		return retryCount;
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

	private static void validateRetryCount(int retryCount) {
		if (retryCount < 0) {
			throw new ApplicationException("retryCount must be greater than or equal to 0");
		}
	}
}
