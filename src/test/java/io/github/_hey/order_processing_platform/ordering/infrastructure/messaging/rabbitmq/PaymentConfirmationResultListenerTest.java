package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.ordering.application.handler.PaymentConfirmationResultHandler;

class PaymentConfirmationResultListenerTest {

	@Test
	void discardsUnrecordableMessageWhenPayloadCannotBeConverted() {
		PaymentConfirmationResultPayloadConverter payloadConverter = mock(
				PaymentConfirmationResultPayloadConverter.class
		);
		PaymentConfirmationResultHandler handler = mock(PaymentConfirmationResultHandler.class);
		PaymentConfirmationResultListener listener = new PaymentConfirmationResultListener(payloadConverter, handler);
		Message message = new Message("{".getBytes(), new MessageProperties());
		when(payloadConverter.convert(message))
				.thenThrow(new PaymentConfirmationResultPayloadConversionException("failed to parse payload"));

		listener.onMessage(message);

		verify(handler, never()).handle(any());
	}
}
