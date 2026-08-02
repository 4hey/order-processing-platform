package io.github._hey.order_processing_platform.ordering.application.outbox;

public enum OutboxMessageStatus {
	PENDING,
	PUBLISHED,
	FAILED
}
