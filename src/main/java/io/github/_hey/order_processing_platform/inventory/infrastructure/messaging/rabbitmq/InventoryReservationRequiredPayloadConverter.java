package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationRequest;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class InventoryReservationRequiredPayloadConverter {

	private final ObjectMapper objectMapper;

	public InventoryReservationRequiredPayloadConverter(ObjectMapper objectMapper) {
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public InventoryReservationRequest convert(Message message) {
		Objects.requireNonNull(message, "message is required");
		InventoryReservationRequiredPayload payload = readPayload(
				new String(message.getBody(), StandardCharsets.UTF_8)
		);
		validatePayload(payload);
		return new InventoryReservationRequest(
				payload.messageId(),
				payload.orderId(),
				toOrderLines(payload.orderLines())
		);
	}

	private InventoryReservationRequiredPayload readPayload(String payloadText) {
		try {
			InventoryReservationRequiredPayload payload = objectMapper.readValue(
					payloadText,
					InventoryReservationRequiredPayload.class
			);
			if (payload == null) {
				throw new InventoryReservationRequiredPayloadConversionException(
						"inventory reservation required payload is required"
				);
			}
			return payload;
		} catch (JacksonException exception) {
			throw new InventoryReservationRequiredPayloadConversionException(
					"failed to parse inventory reservation required payload",
					exception
			);
		}
	}

	private static void validatePayload(InventoryReservationRequiredPayload payload) {
		if (isBlank(payload.messageId())) {
			throw new InventoryReservationRequiredPayloadConversionException("messageId is required");
		}
		if (isBlank(payload.orderId())) {
			throw new InventoryReservationRequiredPayloadConversionException("orderId is required");
		}
		if (payload.orderLines() == null || payload.orderLines().isEmpty()) {
			throw new InventoryReservationRequiredPayloadConversionException("orderLines are required");
		}
		for (InventoryReservationRequiredOrderLinePayload orderLine : payload.orderLines()) {
			if (orderLine == null || isBlank(orderLine.productId())) {
				throw new InventoryReservationRequiredPayloadConversionException(
						"orderLine productId is required"
				);
			}
		}
	}

	private static List<InventoryReservationRequest.OrderLine> toOrderLines(
			List<InventoryReservationRequiredOrderLinePayload> orderLines
	) {
		return orderLines.stream()
				.map(orderLine -> new InventoryReservationRequest.OrderLine(orderLine.productId()))
				.toList();
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
