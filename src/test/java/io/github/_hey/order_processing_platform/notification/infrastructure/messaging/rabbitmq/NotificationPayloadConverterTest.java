package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.notification.application.NotificationRequest;
import io.github._hey.order_processing_platform.notification.application.NotificationType;
import tools.jackson.databind.ObjectMapper;

class NotificationPayloadConverterTest {

	@Test
	void convertsOrderConfirmedPayload() {
		NotificationRequest request = converter().convert(message("""
				{"messageId":"message-001","orderId":"order-001","customerId":"customer-001","confirmedAt":"2026-01-01T00:00:00Z","occurredAt":"2026-01-01T00:00:00Z"}\
				""", NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY));

		assertThat(request.notificationType()).isEqualTo(NotificationType.ORDER_CONFIRMED);
		assertRequiredValues(request);
	}

	@Test
	void convertsOrderCancelledPayload() {
		NotificationRequest request = converter().convert(message("""
				{"messageId":"message-001","orderId":"order-001","customerId":"customer-001","orderLines":[{"productId":"product-001","quantity":1}],"cancellationReason":"PAYMENT_FAILED","cancelledAt":"2026-01-01T00:00:00Z","occurredAt":"2026-01-01T00:00:00Z"}\
				""", NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY));

		assertThat(request.notificationType()).isEqualTo(NotificationType.ORDER_CANCELLED);
		assertRequiredValues(request);
	}

	@Test
	void rejectsMalformedJsonForBothPayloadTypes() {
		assertConversionFails("{", NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY,
				"failed to parse notification payload");
		assertConversionFails("{", NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY,
				"failed to parse notification payload");
	}

	@Test
	void rejectsNullJsonLiteralForBothPayloadTypes() {
		assertConversionFails("null", NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY,
				"notification payload is required");
		assertConversionFails("null", NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY,
				"notification payload is required");
	}

	@Test
	void rejectsMissingOrBlankRequiredValuesForBothPayloadTypes() {
		for (String routingKey : new String[] {
				NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY,
				NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY
		}) {
			assertConversionFails("{\"orderId\":\"order-001\",\"customerId\":\"customer-001\"}", routingKey, "messageId is required");
			assertConversionFails("{\"messageId\":\" \",\"orderId\":\"order-001\",\"customerId\":\"customer-001\"}", routingKey, "messageId is required");
			assertConversionFails("{\"messageId\":\"message-001\",\"customerId\":\"customer-001\"}", routingKey, "orderId is required");
			assertConversionFails("{\"messageId\":\"message-001\",\"orderId\":\" \",\"customerId\":\"customer-001\"}", routingKey, "orderId is required");
			assertConversionFails("{\"messageId\":\"message-001\",\"orderId\":\"order-001\"}", routingKey, "customerId is required");
			assertConversionFails("{\"messageId\":\"message-001\",\"orderId\":\"order-001\",\"customerId\":\" \"}", routingKey, "customerId is required");
		}
	}

	@Test
	void rejectsUnknownRoutingKey() {
		assertConversionFails("{}", "order.unknown", "unknown notification routing key: order.unknown");
	}

	@Test
	void rejectsMissingRoutingKey() {
		assertConversionFails("{}", null, "unknown notification routing key: null");
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new NotificationPayloadConverter(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullMessage() {
		NotificationPayloadConverter converter = new NotificationPayloadConverter(new ObjectMapper());

		assertThatThrownBy(() -> converter.convert(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("message is required");
	}

	private static void assertRequiredValues(NotificationRequest request) {
		assertThat(request.messageId()).isEqualTo("message-001");
		assertThat(request.orderId()).isEqualTo("order-001");
		assertThat(request.customerId()).isEqualTo("customer-001");
	}

	private static void assertConversionFails(String payload, String routingKey, String expectedMessage) {
		assertThatThrownBy(() -> converter().convert(message(payload, routingKey)))
				.isInstanceOf(NotificationPayloadConversionException.class)
				.hasMessage(expectedMessage);
	}

	private static NotificationPayloadConverter converter() {
		return new NotificationPayloadConverter(new ObjectMapper());
	}

	private static Message message(String payload, String routingKey) {
		MessageProperties properties = new MessageProperties();
		properties.setReceivedRoutingKey(routingKey);
		return new Message(payload.getBytes(StandardCharsets.UTF_8), properties);
	}
}
