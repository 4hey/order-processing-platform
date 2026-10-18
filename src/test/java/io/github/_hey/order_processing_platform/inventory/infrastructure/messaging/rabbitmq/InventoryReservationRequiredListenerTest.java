package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationRequest;
import io.github._hey.order_processing_platform.inventory.application.InventoryReservationResult;
import io.github._hey.order_processing_platform.inventory.application.InventoryReservationSimulator;

class InventoryReservationRequiredListenerTest {

	@Test
	void publishesSimulatedResult() {
		InventoryReservationRequiredPayloadConverter payloadConverter =
				mock(InventoryReservationRequiredPayloadConverter.class);
		InventoryReservationSimulator simulator = mock(InventoryReservationSimulator.class);
		RabbitMqInventoryReservationResultPublisher resultPublisher =
				mock(RabbitMqInventoryReservationResultPublisher.class);
		InventoryReservationRequiredListener listener = new InventoryReservationRequiredListener(
				payloadConverter,
				simulator,
				resultPublisher
		);
		Message message = message();
		InventoryReservationRequest request = new InventoryReservationRequest(
				"request-001",
				"order-001",
				List.of(new InventoryReservationRequest.OrderLine("product-001"))
		);
		InventoryReservationResult result = new InventoryReservationResult(
				"inventory-reservation-result:request-001",
				"order-001",
				true,
				Instant.parse("2026-07-27T10:01:00Z")
		);
		when(payloadConverter.convert(message)).thenReturn(request);
		when(simulator.reserve(request)).thenReturn(result);

		listener.onMessage(message);

		InOrder inOrder = inOrder(payloadConverter, simulator, resultPublisher);
		inOrder.verify(payloadConverter).convert(message);
		inOrder.verify(simulator).reserve(request);
		inOrder.verify(resultPublisher).publish(result);
	}

	@Test
	void discardsMessageWhenPayloadCannotBeConverted() {
		InventoryReservationRequiredPayloadConverter payloadConverter =
				mock(InventoryReservationRequiredPayloadConverter.class);
		InventoryReservationSimulator simulator = mock(InventoryReservationSimulator.class);
		RabbitMqInventoryReservationResultPublisher resultPublisher =
				mock(RabbitMqInventoryReservationResultPublisher.class);
		InventoryReservationRequiredListener listener = new InventoryReservationRequiredListener(
				payloadConverter,
				simulator,
				resultPublisher
		);
		Message message = message();
		when(payloadConverter.convert(message)).thenThrow(
				new InventoryReservationRequiredPayloadConversionException("failed to parse payload")
		);

		listener.onMessage(message);

		verify(simulator, never()).reserve(any());
		verify(resultPublisher, never()).publish(any());
	}

	@Test
	void rejectsNullPayloadConverter() {
		assertThatThrownBy(() -> new InventoryReservationRequiredListener(
				null,
				mock(InventoryReservationSimulator.class),
				mock(RabbitMqInventoryReservationResultPublisher.class)
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("payloadConverter is required");
	}

	@Test
	void rejectsNullSimulator() {
		assertThatThrownBy(() -> new InventoryReservationRequiredListener(
				mock(InventoryReservationRequiredPayloadConverter.class),
				null,
				mock(RabbitMqInventoryReservationResultPublisher.class)
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("simulator is required");
	}

	@Test
	void rejectsNullResultPublisher() {
		assertThatThrownBy(() -> new InventoryReservationRequiredListener(
				mock(InventoryReservationRequiredPayloadConverter.class),
				mock(InventoryReservationSimulator.class),
				null
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("resultPublisher is required");
	}

	private static Message message() {
		return new Message("{}".getBytes(), new MessageProperties());
	}
}
