package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class RabbitMqPaymentConfirmationResultPublisher {

	private static final String SUCCEEDED_MESSAGE_TYPE = "PaymentConfirmationSucceeded";
	private static final String FAILED_MESSAGE_TYPE = "PaymentConfirmationFailed";

	private final RabbitTemplate rabbitTemplate;
	private final ObjectMapper objectMapper;

	public RabbitMqPaymentConfirmationResultPublisher(
			RabbitTemplate rabbitTemplate,
			ObjectMapper objectMapper
	) {
		this.rabbitTemplate = Objects.requireNonNull(rabbitTemplate, "rabbitTemplate is required");
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
	}

	public void publish(PaymentConfirmationResult result) {
		Objects.requireNonNull(result, "result is required");
		String payload = serialize(new PaymentConfirmationResultPayload(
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
				PaymentPublishedTopology.EXCHANGE,
				routingKey(result),
				message
		);
	}

	private String serialize(PaymentConfirmationResultPayload payload) {
		try {
			return objectMapper.writeValueAsString(payload);
		} catch (JacksonException exception) {
			throw new PaymentConfirmationResultPublishException(
					"failed to serialize payment confirmation result payload",
					exception
			);
		}
	}

	private static String routingKey(PaymentConfirmationResult result) {
		return result.succeeded()
				? PaymentPublishedTopology.SUCCEEDED_ROUTING_KEY
				: PaymentPublishedTopology.FAILED_ROUTING_KEY;
	}

	private static String messageType(PaymentConfirmationResult result) {
		return result.succeeded() ? SUCCEEDED_MESSAGE_TYPE : FAILED_MESSAGE_TYPE;
	}

	private record PaymentConfirmationResultPayload(
			String messageId,
			String orderId,
			String occurredAt
	) {
	}
}
