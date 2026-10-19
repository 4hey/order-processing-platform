package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationRequest;
import tools.jackson.databind.ObjectMapper;

class InventoryReservationRequiredPayloadConverterTest {

	@Test
	void convertsOrderingInventoryReservationRequiredPayload() {
		InventoryReservationRequiredPayloadConverter converter = converter();
		Message message = message("""
				{"messageId":"request-001","orderId":"order-001","orderLines":[{"productId":"product-001","quantity":2}],"occurredAt":"2026-07-27T10:00:00Z"}\
				""");

		InventoryReservationRequest request = converter.convert(message);

		assertThat(request.messageId()).isEqualTo("request-001");
		assertThat(request.orderId()).isEqualTo("order-001");
		assertThat(request.orderLines()).containsExactly(
				new InventoryReservationRequest.OrderLine("product-001")
		);
	}

	@Test
	void convertsPayloadWithoutOccurredAt() {
		assertConvertsProductId("""
				{"messageId":"request-001","orderId":"order-001","orderLines":[{"productId":"product-001","quantity":2}]}\
				""");
	}

	@Test
	void convertsPayloadWithZeroQuantity() {
		assertConvertsProductId("""
				{"messageId":"request-001","orderId":"order-001","orderLines":[{"productId":"product-001","quantity":0}]}\
				""");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsMalformed() {
		assertConversionFails("{", "failed to parse inventory reservation required payload");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsNullLiteral() {
		assertConversionFails("null", "inventory reservation required payload is required");
	}

	@Test
	void throwsConversionExceptionWhenMessageIdIsMissing() {
		assertConversionFails(
				"""
						{"orderId":"order-001","orderLines":[{"productId":"product-001","quantity":2}]}\
						""",
				"messageId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenMessageIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":" ","orderId":"order-001","orderLines":[{"productId":"product-001","quantity":2}]}\
						""",
				"messageId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderIdIsMissing() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderLines":[{"productId":"product-001","quantity":2}]}\
						""",
				"orderId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":" ","orderLines":[{"productId":"product-001","quantity":2}]}\
						""",
				"orderId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderLinesAreMissing() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001"}\
						""",
				"orderLines are required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderLinesAreEmpty() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","orderLines":[]}\
						""",
				"orderLines are required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderLineIsNull() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","orderLines":[null]}\
						""",
				"orderLine productId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenProductIdIsMissing() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","orderLines":[{"quantity":2}]}\
						""",
				"orderLine productId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenProductIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","orderLines":[{"productId":" ","quantity":2}]}\
						""",
				"orderLine productId is required"
		);
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new InventoryReservationRequiredPayloadConverter(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullMessage() {
		InventoryReservationRequiredPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("message is required");
	}

	private static void assertConversionFails(String payload, String expectedMessage) {
		InventoryReservationRequiredPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(payload)))
				.isInstanceOf(InventoryReservationRequiredPayloadConversionException.class)
				.hasMessage(expectedMessage);
	}

	private static void assertConvertsProductId(String payload) {
		InventoryReservationRequest request = converter().convert(message(payload));

		assertThat(request.orderLines()).containsExactly(
				new InventoryReservationRequest.OrderLine("product-001")
		);
	}

	private static InventoryReservationRequiredPayloadConverter converter() {
		return new InventoryReservationRequiredPayloadConverter(new ObjectMapper());
	}

	private static Message message(String payload) {
		MessageProperties properties = new MessageProperties();
		properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
		properties.setContentEncoding(StandardCharsets.UTF_8.name());
		return new Message(payload.getBytes(StandardCharsets.UTF_8), properties);
	}
}
