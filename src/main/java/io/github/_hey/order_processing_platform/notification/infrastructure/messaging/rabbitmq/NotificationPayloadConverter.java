package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.notification.application.NotificationRequest;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class NotificationPayloadConverter {

	private final ObjectMapper objectMapper;

	public NotificationPayloadConverter(ObjectMapper objectMapper) {
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public NotificationRequest convert(Message message) {
		Objects.requireNonNull(message, "message is required");
		String routingKey = message.getMessageProperties().getReceivedRoutingKey();
		if (routingKey == null) {
			throw new NotificationPayloadConversionException("unknown notification routing key: null");
		}
		String payloadText = new String(message.getBody(), StandardCharsets.UTF_8);
		return switch (routingKey) {
			case NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY ->
					toRequest(readPayload(payloadText, OrderConfirmedPayload.class));
			case NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY ->
					toRequest(readPayload(payloadText, OrderCancelledPayload.class));
			default ->
					throw new NotificationPayloadConversionException(
							"unknown notification routing key: " + routingKey
					);
		};
	}

	private <T extends NotificationPayload> T readPayload(
			String payloadText,
			Class<T> payloadType
	) {
		try {
			T payload = objectMapper.readValue(payloadText, payloadType);
			if (payload == null) {
				throw new NotificationPayloadConversionException("notification payload is required");
			}
			return payload;
		} catch (JacksonException exception) {
			throw new NotificationPayloadConversionException("failed to parse notification payload", exception);
		}
	}

	private static NotificationRequest toRequest(NotificationPayload payload) {
		validatePayload(payload);
		return new NotificationRequest(
				payload.messageId(),
				payload.orderId(),
				payload.customerId(),
				payload.notificationType()
		);
	}

	private static void validatePayload(NotificationPayload payload) {
		if (isBlank(payload.messageId())) {
			throw new NotificationPayloadConversionException("messageId is required");
		}
		if (isBlank(payload.orderId())) {
			throw new NotificationPayloadConversionException("orderId is required");
		}
		if (isBlank(payload.customerId())) {
			throw new NotificationPayloadConversionException("customerId is required");
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
