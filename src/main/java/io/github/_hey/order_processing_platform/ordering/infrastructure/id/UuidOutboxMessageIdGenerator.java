package io.github._hey.order_processing_platform.ordering.infrastructure.id;

import java.util.UUID;

import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;

public class UuidOutboxMessageIdGenerator implements OutboxMessageIdGenerator {

	@Override
	public String generate() {
		return UUID.randomUUID().toString();
	}
}
