package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationRequest;
import tools.jackson.databind.ObjectMapper;

class PaymentConfirmationRequiredPayloadConverterTest {

	@Test
	void convertsOrderingPaymentConfirmationRequiredPayload() {
		PaymentConfirmationRequiredPayloadConverter converter = converter();

		PaymentConfirmationRequest request = converter.convert(message(
				"""
						{"messageId":"request-001","orderId":"order-001","customerId":"customer-001","paymentMethodId":"payment-method-001","occurredAt":"not-an-instant"}\
						"""
		));

		assertThat(request.messageId()).isEqualTo("request-001");
		assertThat(request.orderId()).isEqualTo("order-001");
		assertThat(request.customerId()).isEqualTo("customer-001");
		assertThat(request.paymentMethodId()).isEqualTo("payment-method-001");
	}

	@Test
	void convertsPayloadWithoutOccurredAt() {
		PaymentConfirmationRequest request = converter().convert(message(
				"""
						{"messageId":"request-001","orderId":"order-001","customerId":"customer-001","paymentMethodId":"payment-method-001"}\
						"""
		));

		assertThat(request.customerId()).isEqualTo("customer-001");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsMalformed() {
		assertConversionFails("{", "failed to parse payment confirmation required payload");
	}

	@Test
	void throwsConversionExceptionWhenPayloadIsNullLiteral() {
		assertConversionFails("null", "payment confirmation required payload is required");
	}

	@Test
	void throwsConversionExceptionWhenMessageIdIsMissing() {
		assertConversionFails(
				"""
						{"orderId":"order-001","customerId":"customer-001","paymentMethodId":"payment-method-001"}\
						""",
				"messageId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenMessageIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":" ","orderId":"order-001","customerId":"customer-001","paymentMethodId":"payment-method-001"}\
						""",
				"messageId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderIdIsMissing() {
		assertConversionFails(
				"""
						{"messageId":"request-001","customerId":"customer-001","paymentMethodId":"payment-method-001"}\
						""",
				"orderId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenOrderIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":" ","customerId":"customer-001","paymentMethodId":"payment-method-001"}\
						""",
				"orderId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenCustomerIdIsMissing() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","paymentMethodId":"payment-method-001"}\
						""",
				"customerId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenCustomerIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","customerId":" ","paymentMethodId":"payment-method-001"}\
						""",
				"customerId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenPaymentMethodIdIsMissing() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","customerId":"customer-001"}\
						""",
				"paymentMethodId is required"
		);
	}

	@Test
	void throwsConversionExceptionWhenPaymentMethodIdIsBlank() {
		assertConversionFails(
				"""
						{"messageId":"request-001","orderId":"order-001","customerId":"customer-001","paymentMethodId":" "}\
						""",
				"paymentMethodId is required"
		);
	}

	@Test
	void rejectsNullObjectMapper() {
		assertThatThrownBy(() -> new PaymentConfirmationRequiredPayloadConverter(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("objectMapper is required");
	}

	@Test
	void rejectsNullMessage() {
		PaymentConfirmationRequiredPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("message is required");
	}

	private static void assertConversionFails(String payload, String expectedMessage) {
		PaymentConfirmationRequiredPayloadConverter converter = converter();

		assertThatThrownBy(() -> converter.convert(message(payload)))
				.isInstanceOf(PaymentConfirmationRequiredPayloadConversionException.class)
				.hasMessage(expectedMessage);
	}

	private static PaymentConfirmationRequiredPayloadConverter converter() {
		return new PaymentConfirmationRequiredPayloadConverter(new ObjectMapper());
	}

	private static Message message(String payload) {
		MessageProperties messageProperties = new MessageProperties();
		messageProperties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
		messageProperties.setContentEncoding(StandardCharsets.UTF_8.name());
		return new Message(payload.getBytes(StandardCharsets.UTF_8), messageProperties);
	}
}
