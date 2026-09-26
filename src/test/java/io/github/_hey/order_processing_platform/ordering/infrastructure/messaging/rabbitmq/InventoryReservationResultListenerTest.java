package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.ordering.application.handler.InventoryReservationResultHandler;

class InventoryReservationResultListenerTest {

	@Test
	void discardsUnrecordableMessageWhenPayloadCannotBeConverted() {
		InventoryReservationResultPayloadConverter payloadConverter = mock(
				InventoryReservationResultPayloadConverter.class
		);
		InventoryReservationResultHandler handler = mock(InventoryReservationResultHandler.class);
		InventoryReservationResultListener listener = new InventoryReservationResultListener(payloadConverter, handler);
		Message message = new Message("{".getBytes(), new MessageProperties());
		when(payloadConverter.convert(message))
				.thenThrow(new InventoryReservationResultPayloadConversionException("failed to parse payload"));

		listener.onMessage(message);

		verify(handler, never()).handle(any());
	}
}
