package io.github._hey.order_processing_platform.ordering.application.outbox.payload;

public interface OutboxPayload {

	String messageId();

	String occurredAt();
}
