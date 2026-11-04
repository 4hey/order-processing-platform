package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationRequest;
import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationResult;
import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationSimulator;

class PaymentConfirmationRequiredListenerTest {

	@Test
	void publishesSimulatedResult() {
		PaymentConfirmationRequiredPayloadConverter payloadConverter =
				mock(PaymentConfirmationRequiredPayloadConverter.class);
		PaymentConfirmationSimulator simulator = mock(PaymentConfirmationSimulator.class);
		RabbitMqPaymentConfirmationResultPublisher resultPublisher =
				mock(RabbitMqPaymentConfirmationResultPublisher.class);
		PaymentConfirmationRequiredListener listener = new PaymentConfirmationRequiredListener(
				payloadConverter,
				simulator,
				resultPublisher
		);
		Message message = new Message("{}".getBytes(), new MessageProperties());
		PaymentConfirmationRequest request = new PaymentConfirmationRequest(
				"request-001",
				"order-001",
				"customer-001",
				"payment-method-001"
		);
		PaymentConfirmationResult result = new PaymentConfirmationResult(
				"payment-confirmation-result:request-001",
				"order-001",
				true,
				Instant.EPOCH
		);
		when(payloadConverter.convert(message)).thenReturn(request);
		when(simulator.confirm(request)).thenReturn(result);

		listener.onMessage(message);

		InOrder inOrder = inOrder(payloadConverter, simulator, resultPublisher);
		inOrder.verify(payloadConverter).convert(message);
		inOrder.verify(simulator).confirm(request);
		inOrder.verify(resultPublisher).publish(result);
	}

	@Test
	void discardsMessageWhenPayloadCannotBeConverted() {
		PaymentConfirmationRequiredPayloadConverter payloadConverter =
				mock(PaymentConfirmationRequiredPayloadConverter.class);
		PaymentConfirmationSimulator simulator = mock(PaymentConfirmationSimulator.class);
		RabbitMqPaymentConfirmationResultPublisher resultPublisher =
				mock(RabbitMqPaymentConfirmationResultPublisher.class);
		Message message = new Message("{}".getBytes(), new MessageProperties());
		when(payloadConverter.convert(message)).thenThrow(
				new PaymentConfirmationRequiredPayloadConversionException("failed to parse payload")
		);
		PaymentConfirmationRequiredListener listener = new PaymentConfirmationRequiredListener(
				payloadConverter,
				simulator,
				resultPublisher
		);

		listener.onMessage(message);

		verify(simulator, never()).confirm(any());
		verify(resultPublisher, never()).publish(any());
	}

	@Test
	void rejectsNullPayloadConverter() {
		assertThatThrownBy(() -> new PaymentConfirmationRequiredListener(
				null,
				mock(PaymentConfirmationSimulator.class),
				mock(RabbitMqPaymentConfirmationResultPublisher.class)
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("payloadConverter is required");
	}

	@Test
	void rejectsNullSimulator() {
		assertThatThrownBy(() -> new PaymentConfirmationRequiredListener(
				mock(PaymentConfirmationRequiredPayloadConverter.class),
				null,
				mock(RabbitMqPaymentConfirmationResultPublisher.class)
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("simulator is required");
	}

	@Test
	void rejectsNullResultPublisher() {
		assertThatThrownBy(() -> new PaymentConfirmationRequiredListener(
				mock(PaymentConfirmationRequiredPayloadConverter.class),
				mock(PaymentConfirmationSimulator.class),
				null
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("resultPublisher is required");
	}
}
