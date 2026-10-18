package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationResult;
import tools.jackson.databind.ObjectMapper;

class RabbitMqInventoryReservationResultPublisherTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:01:00Z");

	@Test
	void publishesSucceededResultWithExpectedProtocol() throws Exception {
		assertPublishedResult(
				true,
				InventoryPublishedTopology.SUCCEEDED_ROUTING_KEY,
				"InventoryReservationSucceeded"
		);
	}

	@Test
	void publishesFailedResultWithExpectedProtocol() throws Exception {
		assertPublishedResult(
				false,
				InventoryPublishedTopology.FAILED_ROUTING_KEY,
				"InventoryReservationFailed"
		);
	}

	@Test
	void rejectsNullRabbitTemplate() {
		assertThatThrownBy(() -> new RabbitMqInventoryReservationResultPublisher(
				null,
				new ObjectMapper()
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("rabbitTemplate is required");
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new RabbitMqInventoryReservationResultPublisher(
				mock(RabbitTemplate.class),
				null
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullResult() {
		RabbitMqInventoryReservationResultPublisher publisher =
				new RabbitMqInventoryReservationResultPublisher(
						mock(RabbitTemplate.class),
						new ObjectMapper()
				);

		assertThatThrownBy(() -> publisher.publish(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("result is required");
	}

	private static void assertPublishedResult(
			boolean succeeded,
			String expectedRoutingKey,
			String expectedMessageType
	) throws Exception {
		RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
		ObjectMapper objectMapper = new ObjectMapper();
		RabbitMqInventoryReservationResultPublisher publisher =
				new RabbitMqInventoryReservationResultPublisher(rabbitTemplate, objectMapper);
		InventoryReservationResult result = new InventoryReservationResult(
				"inventory-reservation-result:request-001",
				"order-001",
				succeeded,
				OCCURRED_AT
		);

		publisher.publish(result);

		ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
		verify(rabbitTemplate).send(
				eq(InventoryPublishedTopology.EXCHANGE),
				eq(expectedRoutingKey),
				messageCaptor.capture()
		);
		Message message = messageCaptor.getValue();
		assertThat(objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8)))
				.isEqualTo(objectMapper.readTree("""
						{"messageId":"inventory-reservation-result:request-001","orderId":"order-001","occurredAt":"2026-07-27T10:01:00Z"}\
						"""));
		assertThat(message.getMessageProperties().getMessageId())
				.isEqualTo("inventory-reservation-result:request-001");
		assertThat(message.getMessageProperties().getType()).isEqualTo(expectedMessageType);
		assertThat(message.getMessageProperties().getContentType())
				.isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
		assertThat(message.getMessageProperties().getContentEncoding())
				.isEqualTo(StandardCharsets.UTF_8.name());
	}
}
