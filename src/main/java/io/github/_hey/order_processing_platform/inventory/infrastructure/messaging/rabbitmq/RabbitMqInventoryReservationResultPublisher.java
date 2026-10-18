package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class RabbitMqInventoryReservationResultPublisher {

	private static final String SUCCEEDED_MESSAGE_TYPE = "InventoryReservationSucceeded";
	private static final String FAILED_MESSAGE_TYPE = "InventoryReservationFailed";

	private final RabbitTemplate rabbitTemplate;
	private final ObjectMapper objectMapper;

	public RabbitMqInventoryReservationResultPublisher(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
		this.rabbitTemplate = Objects.requireNonNull(rabbitTemplate, "rabbitTemplate is required");
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public void publish(InventoryReservationResult result) {
		Objects.requireNonNull(result, "result is required");
		String payload = serialize(new InventoryReservationResultPayload(
				result.messageId(),
				result.orderId(),
				result.occurredAt().toString()
		));
		Message message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
				.setContentType(MessageProperties.CONTENT_TYPE_JSON)
				.setContentEncoding(StandardCharsets.UTF_8.name())
				.setMessageId(result.messageId())
				.setType(messageType(result))
				.build();
		rabbitTemplate.send(
				InventoryPublishedTopology.EXCHANGE,
				routingKey(result),
				message
		);
	}

	private String serialize(InventoryReservationResultPayload payload) {
		try {
			return objectMapper.writeValueAsString(payload);
		} catch (JacksonException exception) {
			throw new InventoryReservationResultPublishException(
					"failed to serialize inventory reservation result payload",
					exception
			);
		}
	}

	private static String routingKey(InventoryReservationResult result) {
		return result.succeeded()
				? InventoryPublishedTopology.SUCCEEDED_ROUTING_KEY
				: InventoryPublishedTopology.FAILED_ROUTING_KEY;
	}

	private static String messageType(InventoryReservationResult result) {
		return result.succeeded() ? SUCCEEDED_MESSAGE_TYPE : FAILED_MESSAGE_TYPE;
	}

	private record InventoryReservationResultPayload(
			String messageId,
			String orderId,
			String occurredAt
	) {
	}
}
