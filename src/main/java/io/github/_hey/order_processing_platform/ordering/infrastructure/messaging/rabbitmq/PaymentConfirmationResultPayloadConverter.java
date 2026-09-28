package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.command.InvalidPaymentConfirmationResult;
import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationFailed;
import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationSucceeded;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class PaymentConfirmationResultPayloadConverter {

	static final String SUCCEEDED_ROUTING_KEY = "payment.confirmation.succeeded";
	static final String FAILED_ROUTING_KEY = "payment.confirmation.failed";

	private final ObjectMapper objectMapper;

	public PaymentConfirmationResultPayloadConverter(ObjectMapper objectMapper) {
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public PaymentConfirmationResultCommand convert(Message message) {
		Objects.requireNonNull(message, "message is required");

		String payloadText = new String(message.getBody(), StandardCharsets.UTF_8);
		PaymentConfirmationResultPayload payload = readPayload(payloadText);
		String messageId = payload.messageId();
		if (isBlank(messageId)) {
			throw new PaymentConfirmationResultPayloadConversionException("messageId is required");
		}

		String routingKey = message.getMessageProperties().getReceivedRoutingKey();
		String messageType = messageType(routingKey);
		String orderId = payload.orderId();
		if (messageType == null) {
			return invalid(
					messageId,
					blankToNull(orderId),
					unknownMessageType(routingKey),
					"unknown payment confirmation result routing key"
			);
		}
		if (isBlank(orderId)) {
			return invalid(messageId, null, messageType, "orderId is required");
		}
		if (isBlank(payload.occurredAt())) {
			return invalid(messageId, orderId, messageType, "occurredAt is required");
		}

		Instant occurredAt = parseOccurredAt(payload.occurredAt());
		if (occurredAt == null) {
			return invalid(messageId, orderId, messageType, "occurredAt must be ISO-8601 instant");
		}

		if (PaymentConfirmationSucceeded.MESSAGE_TYPE.equals(messageType)) {
			return new PaymentConfirmationSucceeded(messageId, orderId, occurredAt);
		}
		return new PaymentConfirmationFailed(messageId, orderId, occurredAt);
	}

	private PaymentConfirmationResultPayload readPayload(String payloadText) {
		try {
			PaymentConfirmationResultPayload payload = objectMapper.readValue(
					payloadText,
					PaymentConfirmationResultPayload.class
			);
			if (payload == null) {
				throw new PaymentConfirmationResultPayloadConversionException(
						"payment confirmation result payload is required"
				);
			}
			return payload;
		} catch (JacksonException exception) {
			throw new PaymentConfirmationResultPayloadConversionException(
					"failed to parse payment confirmation result payload",
					exception
			);
		}
	}

	private static String messageType(String routingKey) {
		if (SUCCEEDED_ROUTING_KEY.equals(routingKey)) {
			return PaymentConfirmationSucceeded.MESSAGE_TYPE;
		}
		if (FAILED_ROUTING_KEY.equals(routingKey)) {
			return PaymentConfirmationFailed.MESSAGE_TYPE;
		}
		return null;
	}

	private static InvalidPaymentConfirmationResult invalid(
			String messageId,
			String orderId,
			String messageType,
			String issueReason
	) {
		return new InvalidPaymentConfirmationResult(messageId, orderId, messageType, issueReason);
	}

	private static String unknownMessageType(String routingKey) {
		if (isBlank(routingKey)) {
			return InvalidPaymentConfirmationResult.UNKNOWN_MESSAGE_TYPE;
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
