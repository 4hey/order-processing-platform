package io.github._hey.order_processing_platform.ordering.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.InventoryReservationRequiredPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderLinePayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OutboxPayload;

class JacksonOutboxPayloadSerializerTest {

	@Test
	void serializesOutboxPayloadAsJson() {
		JacksonOutboxPayloadSerializer serializer = new JacksonOutboxPayloadSerializer(new ObjectMapper());
		InventoryReservationRequiredPayload payload = new InventoryReservationRequiredPayload(
				"message-001",
				"order-001",
				List.of(new OrderLinePayload("product-001", 2)),
				"2026-07-27T10:00:00Z"
		);

		String json = serializer.serialize(payload);

		assertThat(json).isEqualTo("""
				{"messageId":"message-001","orderId":"order-001","orderLines":[{"productId":"product-001","quantity":2}],"occurredAt":"2026-07-27T10:00:00Z"}\
				""");
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new JacksonOutboxPayloadSerializer(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullPayload() {
		JacksonOutboxPayloadSerializer serializer = new JacksonOutboxPayloadSerializer(new ObjectMapper());

		assertThatThrownBy(() -> serializer.serialize(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("payload is required");
	}

	@Test
	void throwsApplicationExceptionWhenSerializationFails() {
		JacksonOutboxPayloadSerializer serializer = new JacksonOutboxPayloadSerializer(new ObjectMapper());

		assertThatThrownBy(() -> serializer.serialize(new UnserializablePayload()))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("failed to serialize outbox payload")
				.hasCauseInstanceOf(JsonProcessingException.class);
	}

	private static class UnserializablePayload implements OutboxPayload {

		@Override
		public String messageId() {
			return "message-001";
		}

		@Override
		public String occurredAt() {
			return "2026-07-27T10:00:00Z";
		}

		@SuppressWarnings("unused")
		public String getValue() {
			throw new IllegalStateException("failed");
		}
	}
}
