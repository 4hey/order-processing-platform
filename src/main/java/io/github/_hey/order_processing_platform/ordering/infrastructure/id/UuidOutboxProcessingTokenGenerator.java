package io.github._hey.order_processing_platform.ordering.infrastructure.id;

import java.util.UUID;

import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.port.OutboxProcessingTokenGenerator;

@Component
public class UuidOutboxProcessingTokenGenerator implements OutboxProcessingTokenGenerator {

	@Override
	public String generate() {
		return UUID.randomUUID().toString();
	}
}
