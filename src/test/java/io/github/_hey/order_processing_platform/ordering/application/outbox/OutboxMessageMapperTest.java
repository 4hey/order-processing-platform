package io.github._hey.order_processing_platform.ordering.application.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.InventoryReservationRequiredPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderCancelledPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderConfirmedPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderLinePayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OutboxPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.PaymentConfirmationRequiredPayload;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxPayloadSerializer;
import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.event.InventoryReservationRequired;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderCancelled;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderConfirmed;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderReceived;
import io.github._hey.order_processing_platform.ordering.domain.event.PaymentConfirmationRequired;
import io.github._hey.order_processing_platform.ordering.domain.model.CancellationReason;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

class OutboxMessageMapperTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant CONFIRMED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Instant CANCELLED_AT = Instant.parse("2026-07-27T10:03:00Z");
	private static final OrderId ORDER_ID = OrderId.of("order-001");
	private static final CustomerId CUSTOMER_ID = CustomerId.of("customer-001");
	private static final List<OrderLine> ORDER_LINES = List.of(
			OrderLine.of(ProductId.of("product-001"), Quantity.of(2))
	);
	private static final List<OrderLinePayload> ORDER_LINE_PAYLOADS = List.of(
			new OrderLinePayload("product-001", 2)
	);

	@Test
	void convertsInventoryReservationRequiredToPendingOutboxMessage() {
		CapturingPayloadSerializer serializer = new CapturingPayloadSerializer();
		OutboxMessageMapper mapper = outboxMessageMapperWith(serializer);
		InventoryReservationRequired event = new InventoryReservationRequired(ORDER_ID, ORDER_LINES, OCCURRED_AT);

		OutboxMessage message = singleMessage(mapper, event);

		assertThat(message.id()).isEqualTo("outbox-message-001");
		assertThat(message.eventType()).isEqualTo("InventoryReservationRequired");
		assertThat(message.aggregateType()).isEqualTo("Order");
		assertThat(message.aggregateId()).isEqualTo(ORDER_ID.value());
		assertThat(message.payload()).isEqualTo("payload-1");
		assertThat(message.exchange()).isEqualTo("ordering.events");
		assertThat(message.routingKey()).isEqualTo("inventory.reservation.required");
		assertThat(message.status()).isEqualTo(OutboxMessageStatus.PENDING);
		assertThat(message.occurredAt()).isEqualTo(OCCURRED_AT);
		assertThat(message.publishedAt()).isNull();
		assertThat(message.createdAt()).isEqualTo(CREATED_AT);
		assertThat(message.publishFailureCount()).isZero();
		assertThat(message.lastError()).isNull();
		assertThat(serializer.payloads).containsExactly(new InventoryReservationRequiredPayload(
				message.id(),
				ORDER_ID.value(),
				ORDER_LINE_PAYLOADS,
				OCCURRED_AT.toString()
		));
	}

	@Test
	void convertsPaymentConfirmationRequiredToPendingOutboxMessage() {
		CapturingPayloadSerializer serializer = new CapturingPayloadSerializer();
		OutboxMessageMapper mapper = outboxMessageMapperWith(serializer);
		PaymentConfirmationRequired event = new PaymentConfirmationRequired(
				ORDER_ID, CUSTOMER_ID, PaymentMethodId.of("payment-method-001"), OCCURRED_AT
		);

		OutboxMessage message = singleMessage(mapper, event);

		assertThat(message.id()).isEqualTo("outbox-message-001");
		assertThat(message.eventType()).isEqualTo("PaymentConfirmationRequired");
		assertThat(message.aggregateId()).isEqualTo(ORDER_ID.value());
		assertThat(message.routingKey()).isEqualTo("payment.confirmation.required");
		assertThat(serializer.payloads).containsExactly(new PaymentConfirmationRequiredPayload(
				message.id(),
				ORDER_ID.value(),
				CUSTOMER_ID.value(),
				"payment-method-001",
				OCCURRED_AT.toString()
		));
	}

	@Test
	void convertsOrderConfirmedToPendingOutboxMessage() {
		CapturingPayloadSerializer serializer = new CapturingPayloadSerializer();
		OutboxMessageMapper mapper = outboxMessageMapperWith(serializer);
		OrderConfirmed event = new OrderConfirmed(ORDER_ID, CUSTOMER_ID, CONFIRMED_AT, OCCURRED_AT);

		OutboxMessage message = singleMessage(mapper, event);

		assertThat(message.id()).isEqualTo("outbox-message-001");
		assertThat(message.eventType()).isEqualTo("OrderConfirmed");
		assertThat(message.aggregateId()).isEqualTo(ORDER_ID.value());
		assertThat(message.routingKey()).isEqualTo("order.confirmed");
		assertThat(serializer.payloads).containsExactly(new OrderConfirmedPayload(
				message.id(),
				ORDER_ID.value(),
				CUSTOMER_ID.value(),
				CONFIRMED_AT.toString(),
				OCCURRED_AT.toString()
		));
	}

	@Test
	void convertsOrderCancelledToPendingOutboxMessage() {
		CapturingPayloadSerializer serializer = new CapturingPayloadSerializer();
		OutboxMessageMapper mapper = outboxMessageMapperWith(serializer);
		OrderCancelled event = new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				ORDER_LINES,
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		);

		OutboxMessage message = singleMessage(mapper, event);

		assertThat(message.id()).isEqualTo("outbox-message-001");
		assertThat(message.eventType()).isEqualTo("OrderCancelled");
		assertThat(message.aggregateId()).isEqualTo(ORDER_ID.value());
		assertThat(message.routingKey()).isEqualTo("order.cancelled");
		assertThat(serializer.payloads).containsExactly(new OrderCancelledPayload(
				message.id(),
				ORDER_ID.value(),
				CUSTOMER_ID.value(),
				ORDER_LINE_PAYLOADS,
				CancellationReason.PAYMENT_FAILED.name(),
				CANCELLED_AT.toString(),
				OCCURRED_AT.toString()
		));
	}

	@Test
	void doesNotConvertNonDeliverableDomainEventToOutboxMessage() {
		OutboxMessageMapper mapper = outboxMessageMapper();
		OrderReceived event = new OrderReceived(ORDER_ID, CUSTOMER_ID, OCCURRED_AT);

		assertThat(mapper.toOutboxMessages(List.of(event), CREATED_AT)).isEmpty();
	}

	@Test
	void convertsOnlyDeliverableDomainEventsToOutboxMessages() {
		OutboxMessageMapper mapper = outboxMessageMapper();
		List<OutboxMessage> messages = mapper.toOutboxMessages(List.of(
				new OrderReceived(ORDER_ID, CUSTOMER_ID, OCCURRED_AT),
				new InventoryReservationRequired(ORDER_ID, ORDER_LINES, OCCURRED_AT)
		), CREATED_AT);

		assertThat(messages)
					.extracting(OutboxMessage::eventType)
					.containsExactly("InventoryReservationRequired");
	}

	@Test
	void returnsEmptyOutboxMessagesWhenDomainEventsAreEmpty() {
		OutboxMessageMapper mapper = outboxMessageMapper();

		assertThat(mapper.toOutboxMessages(List.of(), CREATED_AT)).isEmpty();
	}

	@Test
	void rejectsNullPayloadSerializer() {
		assertThatThrownBy(() -> new OutboxMessageMapper(null, fixedOutboxMessageIdGenerator()))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("payloadSerializer is required");
	}

	@Test
	void rejectsNullMessageIdGenerator() {
		assertThatThrownBy(() -> new OutboxMessageMapper(new CapturingPayloadSerializer(), null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("messageIdGenerator is required");
	}

	@Test
	void rejectsNullDomainEventsWhenConvertingDomainEvents() {
		OutboxMessageMapper mapper = outboxMessageMapper();

		assertThatThrownBy(() -> mapper.toOutboxMessages(null, CREATED_AT))
					.isInstanceOf(ApplicationException.class)
					.hasMessage("domainEvents is required");
	}

	@Test
	void rejectsDomainEventsContainingNullWhenConvertingDomainEvents() {
		OutboxMessageMapper mapper = outboxMessageMapper();

		assertThatThrownBy(() -> mapper.toOutboxMessages(Arrays.asList((DomainEvent) null), CREATED_AT))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("domainEvent is required");
	}

	@Test
	void rejectsNullCreatedAtWhenConvertingDomainEvents() {
		OutboxMessageMapper mapper = outboxMessageMapper();
		List<DomainEvent> events = List.of(new InventoryReservationRequired(ORDER_ID, ORDER_LINES, OCCURRED_AT));

		assertThatThrownBy(() -> mapper.toOutboxMessages(events, null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("createdAt is required");
	}

	private static OutboxMessage singleMessage(OutboxMessageMapper mapper, DomainEvent event) {
		return mapper.toOutboxMessages(List.of(event), CREATED_AT)
				.getFirst();
	}

	private static OutboxMessageMapper outboxMessageMapper() {
		return outboxMessageMapperWith(new CapturingPayloadSerializer());
	}

	private static OutboxMessageMapper outboxMessageMapperWith(CapturingPayloadSerializer serializer) {
		return new OutboxMessageMapper(serializer, fixedOutboxMessageIdGenerator());
	}

	private static OutboxMessageIdGenerator fixedOutboxMessageIdGenerator() {
		return () -> "outbox-message-001";
	}

	private static class CapturingPayloadSerializer implements OutboxPayloadSerializer {

		private final List<OutboxPayload> payloads = new ArrayList<>();

		@Override
		public String serialize(OutboxPayload payload) {
			payloads.add(payload);
			return "payload-" + payloads.size();
		}
	}
}
