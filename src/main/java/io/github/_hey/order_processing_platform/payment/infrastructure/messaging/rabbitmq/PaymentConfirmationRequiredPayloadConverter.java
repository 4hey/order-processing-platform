package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationRequest;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class PaymentConfirmationRequiredPayloadConverter {

	private final ObjectMapper objectMapper;

	public PaymentConfirmationRequiredPayloadConverter(ObjectMapper objectMapper) {
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public PaymentConfirmationRequest convert(Message message) {
		Objects.requireNonNull(message, "message is required");
		PaymentConfirmationRequiredPayload payload = readPayload(
				new String(message.getBody(), StandardCharsets.UTF_8)
		);
		validatePayload(payload);
		return new PaymentConfirmationRequest(
				payload.messageId(),
				payload.orderId(),
				payload.customerId(),
				payload.paymentMethodId()
		);
	}

	private PaymentConfirmationRequiredPayload readPayload(String payloadText) {
		try {
			PaymentConfirmationRequiredPayload payload = objectMapper.readValue(
					payloadText,
					PaymentConfirmationRequiredPayload.class
			);
			if (payload == null) {
				throw new PaymentConfirmationRequiredPayloadConversionException(
						"payment confirmation required payload is required"
				);
			}
			return payload;
		} catch (JacksonException exception) {
			throw new PaymentConfirmationRequiredPayloadConversionException(
					"failed to parse payment confirmation required payload",
					exception
			);
		}
	}

	private static void validatePayload(PaymentConfirmationRequiredPayload payload) {
		if (isBlank(payload.messageId())) {
			throw new PaymentConfirmationRequiredPayloadConversionException("messageId is required");
		}
		if (isBlank(payload.orderId())) {
			throw new PaymentConfirmationRequiredPayloadConversionException("orderId is required");
		}
		if (isBlank(payload.customerId())) {
			throw new PaymentConfirmationRequiredPayloadConversionException("customerId is required");
		}
		if (isBlank(payload.paymentMethodId())) {
			throw new PaymentConfirmationRequiredPayloadConversionException("paymentMethodId is required");
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
