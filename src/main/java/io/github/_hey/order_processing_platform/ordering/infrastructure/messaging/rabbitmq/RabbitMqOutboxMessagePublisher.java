package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;

@Component
public class RabbitMqOutboxMessagePublisher implements OutboxMessagePublisher {

	private final RabbitTemplate rabbitTemplate;

	public RabbitMqOutboxMessagePublisher(RabbitTemplate rabbitTemplate) {
		this.rabbitTemplate = Objects.requireNonNull(rabbitTemplate, "rabbitTemplate is required");
	}

	@Override
	public void publish(OutboxMessage outboxMessage) {
		Objects.requireNonNull(outboxMessage, "outboxMessage is required");
		Message message = MessageBuilder.withBody(outboxMessage.payload().getBytes(StandardCharsets.UTF_8))
				.setContentType(MessageProperties.CONTENT_TYPE_JSON)
				.setContentEncoding(StandardCharsets.UTF_8.name())
				.setMessageId(outboxMessage.id())
				.setType(outboxMessage.eventType())
				.build();
		rabbitTemplate.send(outboxMessage.exchange(), outboxMessage.routingKey(), message);
	}
}
