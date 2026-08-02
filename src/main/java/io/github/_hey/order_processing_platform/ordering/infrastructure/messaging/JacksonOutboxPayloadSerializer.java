package io.github._hey.order_processing_platform.ordering.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OutboxPayload;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxPayloadSerializer;

public class JacksonOutboxPayloadSerializer implements OutboxPayloadSerializer {

	private final ObjectMapper objectMapper;

	public JacksonOutboxPayloadSerializer(ObjectMapper objectMapper) {
		validateObjectMapper(objectMapper);
		this.objectMapper = objectMapper;
	}

	@Override
	public String serialize(OutboxPayload payload) {
		validatePayload(payload);
		try {
			return objectMapper.writeValueAsString(payload);
		} catch (JsonProcessingException exception) {
			throw new ApplicationException("failed to serialize outbox payload", exception);
		}
	}

	private static void validateObjectMapper(ObjectMapper objectMapper) {
		if (objectMapper == null) {
			throw new ApplicationException("objectMapper is required");
		}
	}

	private static void validatePayload(OutboxPayload payload) {
		if (payload == null) {
			throw new ApplicationException("payload is required");
		}
	}
}
