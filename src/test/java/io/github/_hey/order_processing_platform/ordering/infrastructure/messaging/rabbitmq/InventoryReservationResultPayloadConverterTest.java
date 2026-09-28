package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.ordering.application.command.InvalidInventoryReservationResult;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationFailed;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationSucceeded;
import tools.jackson.databind.ObjectMapper;

class InventoryReservationResultPayloadConverterTest {

	private static final String OCCURRED_AT = "2026-07-27T10:00:00Z";

	@Test
	void convertsSucceededPayloadUsingRoutingKey() {
		InventoryReservationResultPayloadConverter converter = converter();

		InventoryReservationResultCommand command = converter.convert(message(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InventoryReservationSucceeded.class, succeeded -> {
			assertThat(succeeded.messageId()).isEqualTo("message-001");
			assertThat(succeeded.orderId()).isEqualTo("order-001");
			assertThat(succeeded.occurredAt().toString()).isEqualTo(OCCURRED_AT);
			assertThat(succeeded.messageType()).isEqualTo("InventoryReservationSucceeded");
		});
	}

	@Test
	void convertsFailedPayloadUsingRoutingKey() {
		InventoryReservationResultPayloadConverter converter = converter();

		InventoryReservationResultCommand command = converter.convert(message(
				InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","failureReason":"SHORTAGE","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InventoryReservationFailed.class, failed -> {
			assertThat(failed.messageId()).isEqualTo("message-001");
			assertThat(failed.orderId()).isEqualTo("order-001");
			assertThat(failed.failureReason()).isEqualTo("SHORTAGE");
			assertThat(failed.occurredAt().toString()).isEqualTo(OCCURRED_AT);
			assertThat(failed.messageType()).isEqualTo("InventoryReservationFailed");
		});
	}

	@Test
	void returnsInvalidCommandForUnknownRoutingKeyWhenMessageIdCanBeRead() {
		InventoryReservationResultPayloadConverter converter = converter();

		InventoryReservationResultCommand command = converter.convert(message(
				"inventory.reservation.unknown",
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidInventoryReservationResult.class, invalid -> {
			assertThat(invalid.messageId()).isEqualTo("message-001");
			assertThat(invalid.orderId()).isEqualTo("order-001");
			assertThat(invalid.messageType()).isEqualTo("inventory.reservation.unknown");
			assertThat(invalid.issueReason()).isEqualTo("unknown inventory reservation result routing key");
		});
	}

	@Test
	void returnsInvalidCommandForMissingOrderId() {
		InventoryReservationResultPayloadConverter converter = converter();

		InventoryReservationResultCommand command = converter.convert(message(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"message-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidInventoryReservationResult.class, invalid -> {
			assertThat(invalid.orderId()).isNull();
			assertThat(invalid.messageType()).isEqualTo("InventoryReservationSucceeded");
			assertThat(invalid.issueReason()).isEqualTo("orderId is required");
		});
	}

	@Test
	void returnsInvalidCommandForMissingFailureReasonOnFailedResult() {
		InventoryReservationResultPayloadConverter converter = converter();

		InventoryReservationResultCommand command = converter.convert(message(
				InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidInventoryReservationResult.class, invalid -> {
			assertThat(invalid.orderId()).isEqualTo("order-001");
			assertThat(invalid.messageType()).isEqualTo("InventoryReservationFailed");
			assertThat(invalid.issueReason()).isEqualTo("failureReason is required");
		});
	}

	@Test
	void returnsInvalidCommandForInvalidOccurredAt() {
		InventoryReservationResultPayloadConverter converter = converter();

		InventoryReservationResultCommand command = converter.convert(message(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"message-001","orderId":"order-001","occurredAt":"not-instant"}\
						"""
		));

		assertThat(command).isInstanceOfSatisfying(InvalidInventoryReservationResult.class, invalid ->
				assertThat(invalid.issueReason()).isEqualTo("occurredAt must be ISO-8601 instant")
		);
	}

	@Test
	void throwsConversionExceptionWhenMessageIdCannotBeRead() {
		InventoryReservationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"""
						{"orderId":"order-001","occurredAt":"2026-07-27T10:00:00Z"}\
						"""
		)))
				.isInstanceOf(InventoryReservationResultPayloadConversionException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsMalformed() {
		InventoryReservationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"{"
		)))
				.isInstanceOf(InventoryReservationResultPayloadConversionException.class)
				.hasMessage("failed to parse inventory reservation result payload");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsNullLiteral() {
		InventoryReservationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"null"
		)))
				.isInstanceOf(InventoryReservationResultPayloadConversionException.class)
				.hasMessage("inventory reservation result payload is required");
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new InventoryReservationResultPayloadConverter(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullMessage() {
		InventoryReservationResultPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("message is required");
	}

	private static InventoryReservationResultPayloadConverter converter() {
		return new InventoryReservationResultPayloadConverter(new ObjectMapper());
	}

	private static Message message(String routingKey, String payload) {
		MessageProperties messageProperties = new MessageProperties();
		messageProperties.setReceivedRoutingKey(routingKey);
		messageProperties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
		messageProperties.setContentEncoding(StandardCharsets.UTF_8.name());
		return new Message(payload.getBytes(StandardCharsets.UTF_8), messageProperties);
	}
}
