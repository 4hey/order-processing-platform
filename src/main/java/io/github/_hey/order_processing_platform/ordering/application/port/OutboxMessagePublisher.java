package io.github._hey.order_processing_platform.ordering.application.port;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;

public interface OutboxMessagePublisher {

	void publish(OutboxMessage message);
}
