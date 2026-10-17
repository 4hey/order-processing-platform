package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.ordering.application.command.InvalidPaymentConfirmationResult;
import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationFailed;
import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationSucceeded;
import tools.jackson.databind.ObjectMapper;

class PaymentConfirmationResultPayloadConverterTest {

	private static final String OCCURRED_AT = "2026-07-27T10:00:00Z";

	@Test
	void convertsSucceededPayloadUsingRoutingKey() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		PaymentConfirmationResultCommand command = converter.convert(message(
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(PaymentConfirmationSucceeded.class, succeeded -> {
			assertThat(succeeded.messageId()).isEqualTo("message-001");
			assertThat(succeeded.orderId()).isEqualTo("order-001");
			assertThat(succeeded.occurredAt().toString()).isEqualTo(OCCURRED_AT);
			assertThat(succeeded.messageType()).isEqualTo("PaymentConfirmationSucceeded");
		});
	}

	@Test
	void convertsFailedPayloadUsingRoutingKey() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		PaymentConfirmationResultCommand command = converter.convert(message(
				PaymentConfirmationResultConsumerTopology.FAILED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","failureReason":"DECLINED","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(PaymentConfirmationFailed.class, failed -> {
			assertThat(failed.messageId()).isEqualTo("message-001");
			assertThat(failed.orderId()).isEqualTo("order-001");
			assertThat(failed.occurredAt().toString()).isEqualTo(OCCURRED_AT);
			assertThat(failed.messageType()).isEqualTo("PaymentConfirmationFailed");
		});
	}

	@Test
	void convertsFailedPayloadWithoutFailureReasonUsingRoutingKey() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		PaymentConfirmationResultCommand command = converter.convert(message(
				PaymentConfirmationResultConsumerTopology.FAILED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(PaymentConfirmationFailed.class, failed -> {
			assertThat(failed.messageId()).isEqualTo("message-001");
			assertThat(failed.orderId()).isEqualTo("order-001");
			assertThat(failed.occurredAt().toString()).isEqualTo(OCCURRED_AT);
			assertThat(failed.messageType()).isEqualTo("PaymentConfirmationFailed");
		});
	}

	@Test
	void returnsInvalidCommandForUnknownRoutingKeyWhenMessageIdCanBeRead() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		PaymentConfirmationResultCommand command = converter.convert(message(
				"payment.confirmation.unknown",
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidPaymentConfirmationResult.class, invalid -> {
			assertThat(invalid.messageId()).isEqualTo("message-001");
			assertThat(invalid.orderId()).isEqualTo("order-001");
			assertThat(invalid.messageType()).isEqualTo("payment.confirmation.unknown");
			assertThat(invalid.issueReason()).isEqualTo("unknown payment confirmation result routing key");
		});
	}

	@Test
	void returnsInvalidCommandForMissingOrderId() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		PaymentConfirmationResultCommand command = converter.convert(message(
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"message-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidPaymentConfirmationResult.class, invalid -> {
			assertThat(invalid.orderId()).isNull();
			assertThat(invalid.messageType()).isEqualTo("PaymentConfirmationSucceeded");
			assertThat(invalid.issueReason()).isEqualTo("orderId is required");
		});
	}

	@Test
	void returnsInvalidCommandForInvalidOccurredAt() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		PaymentConfirmationResultCommand command = converter.convert(message(
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"not-instant"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidPaymentConfirmationResult.class, invalid ->
				assertThat(invalid.issueReason()).isEqualTo("occurredAt must be ISO-8601 instant")
		);
	}

	@Test
	void throwsConversionExceptionWhenMessageIdCannotBeRead() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY,
				"""
						{"orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		)))
				.isInstanceOf(PaymentConfirmationResultPayloadConversionException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsMalformed() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY,
				"{"
		)))
				.isInstanceOf(PaymentConfirmationResultPayloadConversionException.class)
				.hasMessage("failed to parse payment confirmation result payload");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsNullLiteral() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY,
				"null"
		)))
				.isInstanceOf(PaymentConfirmationResultPayloadConversionException.class)
				.hasMessage("payment confirmation result payload is required");
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new PaymentConfirmationResultPayloadConverter(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullMessage() {
		PaymentConfirmationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("message is required");
	}

	private static PaymentConfirmationResultPayloadConverter converter() {
		return new PaymentConfirmationResultPayloadConverter(new ObjectMapper());
	}

	private static Message message(String routingKey, String payload) {
		MessageProperties messageProperties = new MessageProperties();
		messageProperties.setReceivedRoutingKey(routingKey);
		messageProperties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
		messageProperties.setContentEncoding(StandardCharsets.UTF_8.name());
		return new Message(payload.getBytes(StandardCharsets.UTF_8), messageProperties);
	}
}
