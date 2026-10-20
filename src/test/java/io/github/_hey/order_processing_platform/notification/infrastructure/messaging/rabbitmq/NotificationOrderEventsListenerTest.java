package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.notification.application.NotificationRequest;
import io.github._hey.order_processing_platform.notification.application.NotificationSimulator;
import io.github._hey.order_processing_platform.notification.application.NotificationType;

class NotificationOrderEventsListenerTest {

	@Test
	void invokesConverterThenSimulatorForOrderConfirmed() {
		assertSimulatorIsInvoked(NotificationType.ORDER_CONFIRMED);
	}

	@Test
	void invokesConverterThenSimulatorForOrderCancelled() {
		assertSimulatorIsInvoked(NotificationType.ORDER_CANCELLED);
	}

	@Test
	void discardsMessageWhenPayloadCannotBeConverted() {
		NotificationPayloadConverter converter = mock(NotificationPayloadConverter.class);
		NotificationSimulator simulator = mock(NotificationSimulator.class);
		Message message = message();
		when(converter.convert(message)).thenThrow(
				new NotificationPayloadConversionException("failed to parse notification payload")
		);

		new NotificationOrderEventsListener(converter, simulator).onMessage(message);

		verify(simulator, never()).notify(any());
	}

	private static void assertSimulatorIsInvoked(NotificationType notificationType) {
		NotificationPayloadConverter converter = mock(NotificationPayloadConverter.class);
		NotificationSimulator simulator = mock(NotificationSimulator.class);
		Message message = message();
		NotificationRequest request = new NotificationRequest(
				"message-001", "order-001", "customer-001", notificationType
		);
		when(converter.convert(message)).thenReturn(request);

		new NotificationOrderEventsListener(converter, simulator).onMessage(message);

		InOrder inOrder = inOrder(converter, simulator);
		inOrder.verify(converter).convert(message);
		inOrder.verify(simulator).notify(request);
	}

	private static Message message() {
		return new Message("{}".getBytes(), new MessageProperties());
	}
}
