package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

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

import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationResult;
import tools.jackson.databind.ObjectMapper;

class RabbitMqPaymentConfirmationResultPublisherTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:01:00Z");

	@Test
	void publishesSucceededResultWithExpectedProtocol() throws Exception {
		assertPublishedResult(
				true,
				PaymentPublishedTopology.SUCCEEDED_ROUTING_KEY,
				"PaymentConfirmationSucceeded"
		);
	}

	@Test
	void publishesFailedResultWithExpectedProtocol() throws Exception {
		assertPublishedResult(
				false,
				PaymentPublishedTopology.FAILED_ROUTING_KEY,
				"PaymentConfirmationFailed"
		);
	}

	@Test
	void rejectsNullRabbitTemplate() {
		assertThatThrownBy(() -> new RabbitMqPaymentConfirmationResultPublisher(
				null,
				new ObjectMapper()
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("rabbitTemplate is required");
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new RabbitMqPaymentConfirmationResultPublisher(
				mock(RabbitTemplate.class),
				null
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullResult() {
		RabbitMqPaymentConfirmationResultPublisher publisher =
				new RabbitMqPaymentConfirmationResultPublisher(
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
		RabbitMqPaymentConfirmationResultPublisher publisher =
				new RabbitMqPaymentConfirmationResultPublisher(rabbitTemplate, objectMapper);
		PaymentConfirmationResult result = new PaymentConfirmationResult(
				"payment-confirmation-result:request-001",
				"order-001",
				succeeded,
				OCCURRED_AT
		);

		publisher.publish(result);

		ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
		verify(rabbitTemplate).send(
				eq(PaymentPublishedTopology.EXCHANGE),
				eq(expectedRoutingKey),
				messageCaptor.capture()
		);
		Message message = messageCaptor.getValue();
		assertThat(objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8)))
				.isEqualTo(objectMapper.readTree(
						"{\"messageId\":\"payment-confirmation-result:request-001\",\"orderId\":\"order-001\",\"occurredAt\":\"2026-07-27T10:01:00Z\"}"
				));
		assertThat(message.getMessageProperties().getMessageId())
				.isEqualTo("payment-confirmation-result:request-001");
		assertThat(message.getMessageProperties().getType()).isEqualTo(expectedMessageType);
		assertThat(message.getMessageProperties().getContentType())
				.isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
		assertThat(message.getMessageProperties().getContentEncoding())
				.isEqualTo(StandardCharsets.UTF_8.name());
	}
}
