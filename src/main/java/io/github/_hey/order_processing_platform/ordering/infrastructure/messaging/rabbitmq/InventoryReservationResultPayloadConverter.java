package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.command.InvalidInventoryReservationResult;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationFailed;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationSucceeded;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class InventoryReservationResultPayloadConverter {

	static final String SUCCEEDED_ROUTING_KEY = "inventory.reservation.succeeded";
	static final String FAILED_ROUTING_KEY = "inventory.reservation.failed";

	private final ObjectMapper objectMapper;

	public InventoryReservationResultPayloadConverter(ObjectMapper objectMapper) {
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public InventoryReservationResultCommand convert(Message message) {
		Objects.requireNonNull(message, "message is required");

		String payloadText = new String(message.getBody(), StandardCharsets.UTF_8);
		InventoryReservationResultPayload payload = readPayload(payloadText);
		String messageId = payload.messageId();
		if (isBlank(messageId)) {
			throw new InventoryReservationResultPayloadConversionException("messageId is required");
		}

		String routingKey = message.getMessageProperties().getReceivedRoutingKey();
		String messageType = messageType(routingKey);
		String orderId = payload.orderId();
		if (messageType == null) {
			return invalid(
					messageId,
					blankToNull(orderId),
					unknownMessageType(routingKey),
					"unknown inventory reservation result routing key"
			);
		}
		if (isBlank(orderId)) {
			return invalid(messageId, null, messageType, "orderId is required");
		}
		if (InventoryReservationFailed.MESSAGE_TYPE.equals(messageType) && isBlank(payload.failureReason())) {
			return invalid(messageId, orderId, messageType, "failureReason is required");
		}
		if (isBlank(payload.occurredAt())) {
			return invalid(messageId, orderId, messageType, "occurredAt is required");
		}

		Instant occurredAt = parseOccurredAt(payload.occurredAt());
		if (occurredAt == null) {
			return invalid(messageId, orderId, messageType, "occurredAt must be ISO-8601 instant");
		}

		if (InventoryReservationSucceeded.MESSAGE_TYPE.equals(messageType)) {
			return new InventoryReservationSucceeded(messageId, orderId, occurredAt);
		}
		return new InventoryReservationFailed(messageId, orderId, payload.failureReason(), occurredAt);
	}

	private InventoryReservationResultPayload readPayload(String payloadText) {
		try {
			InventoryReservationResultPayload payload = objectMapper.readValue(
					payloadText,
					InventoryReservationResultPayload.class
			);
			if (payload == null) {
				throw new InventoryReservationResultPayloadConversionException(
						"inventory reservation result payload is required"
				);
			}
			return payload;
		} catch (JacksonException exception) {
			throw new InventoryReservationResultPayloadConversionException(
					"failed to parse inventory reservation result payload",
					exception
			);
		}
	}

	private static String messageType(String routingKey) {
		if (SUCCEEDED_ROUTING_KEY.equals(routingKey)) {
			return InventoryReservationSucceeded.MESSAGE_TYPE;
		}
		if (FAILED_ROUTING_KEY.equals(routingKey)) {
			return InventoryReservationFailed.MESSAGE_TYPE;
		}
		return null;
	}

	private static InvalidInventoryReservationResult invalid(
			String messageId,
			String orderId,
			String messageType,
			String issueReason
	) {
		return new InvalidInventoryReservationResult(messageId, orderId, messageType, issueReason);
	}

	private static String unknownMessageType(String routingKey) {
		if (isBlank(routingKey)) {
			return InvalidInventoryReservationResult.UNKNOWN_MESSAGE_TYPE;
		}
		return routingKey;
	}

	private static Instant parseOccurredAt(String occurredAt) {
		try {
			return Instant.parse(occurredAt);
		} catch (DateTimeParseException exception) {
			return null;
		}
	}

	private static String blankToNull(String value) {
		if (isBlank(value)) {
			return null;
		}
		return value;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

}
