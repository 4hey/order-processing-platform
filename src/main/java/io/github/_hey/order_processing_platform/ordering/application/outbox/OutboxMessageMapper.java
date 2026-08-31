package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.InventoryReservationRequiredPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderCancelledPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderConfirmedPayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OrderLinePayload;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.PaymentConfirmationRequiredPayload;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxPayloadSerializer;
import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.event.InventoryReservationRequired;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderCancelled;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderConfirmed;
import io.github._hey.order_processing_platform.ordering.domain.event.PaymentConfirmationRequired;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;

@Component
public class OutboxMessageMapper {

	private static final String ORDER_AGGREGATE_TYPE = "Order";
	private static final String ORDERING_EVENTS_EXCHANGE = "ordering.events";

	private final OutboxPayloadSerializer payloadSerializer;
	private final OutboxMessageIdGenerator messageIdGenerator;

	public OutboxMessageMapper(
			OutboxPayloadSerializer payloadSerializer,
			OutboxMessageIdGenerator messageIdGenerator
	) {
		validatePayloadSerializer(payloadSerializer);
		validateMessageIdGenerator(messageIdGenerator);
		this.payloadSerializer = payloadSerializer;
		this.messageIdGenerator = messageIdGenerator;
	}

	public List<OutboxMessage> toOutboxMessages(List<DomainEvent> domainEvents, Instant createdAt) {
		validateDomainEvents(domainEvents);
		validateCreatedAt(createdAt);
		return domainEvents.stream()
				.map(domainEvent -> toOutboxMessage(domainEvent, createdAt))
				.flatMap(Optional::stream)
				.toList();
	}

	private static void validateDomainEvents(List<DomainEvent> domainEvents) {
		if (domainEvents == null) {
			throw new ApplicationException("domainEvents is required");
		}
		for (DomainEvent domainEvent : domainEvents) {
			if (domainEvent == null) {
				throw new ApplicationException("domainEvent is required");
			}
		}
	}

	private static void validateCreatedAt(Instant createdAt) {
		if (createdAt == null) {
			throw new ApplicationException("createdAt is required");
		}
	}

	private static void validatePayloadSerializer(OutboxPayloadSerializer payloadSerializer) {
		if (payloadSerializer == null) {
			throw new ApplicationException("payloadSerializer is required");
		}
	}

	private static void validateMessageIdGenerator(OutboxMessageIdGenerator messageIdGenerator) {
		if (messageIdGenerator == null) {
			throw new ApplicationException("messageIdGenerator is required");
		}
	}

	private Optional<OutboxMessage> toOutboxMessage(DomainEvent domainEvent, Instant createdAt) {
		if (domainEvent instanceof InventoryReservationRequired event) {
			return Optional.of(toOutboxMessage(event, createdAt));
		}
		if (domainEvent instanceof PaymentConfirmationRequired event) {
			return Optional.of(toOutboxMessage(event, createdAt));
		}
		if (domainEvent instanceof OrderConfirmed event) {
			return Optional.of(toOutboxMessage(event, createdAt));
		}
		if (domainEvent instanceof OrderCancelled event) {
			return Optional.of(toOutboxMessage(event, createdAt));
		}
		return Optional.empty();
	}

	private OutboxMessage toOutboxMessage(InventoryReservationRequired event, Instant createdAt) {
		String messageId = messageIdGenerator.generate();
		return pending(
				messageId,
				"InventoryReservationRequired",
				event.orderId().value(),
				payloadSerializer.serialize(new InventoryReservationRequiredPayload(
						messageId,
						event.orderId().value(),
						toPayloadOrderLines(event.orderLines()),
						event.occurredAt().toString()
				)),
				"inventory.reservation.required",
				event.occurredAt(),
				createdAt
		);
	}

	private OutboxMessage toOutboxMessage(PaymentConfirmationRequired event, Instant createdAt) {
		String messageId = messageIdGenerator.generate();
		return pending(
				messageId,
				"PaymentConfirmationRequired",
				event.orderId().value(),
				payloadSerializer.serialize(new PaymentConfirmationRequiredPayload(
						messageId,
						event.orderId().value(),
						event.customerId().value(),
						event.occurredAt().toString()
				)),
				"payment.confirmation.required",
				event.occurredAt(),
				createdAt
		);
	}

	private OutboxMessage toOutboxMessage(OrderConfirmed event, Instant createdAt) {
		String messageId = messageIdGenerator.generate();
		return pending(
				messageId,
				"OrderConfirmed",
				event.orderId().value(),
				payloadSerializer.serialize(new OrderConfirmedPayload(
						messageId,
						event.orderId().value(),
						event.customerId().value(),
						event.confirmedAt().toString(),
						event.occurredAt().toString()
				)),
				"order.confirmed",
				event.occurredAt(),
				createdAt
		);
	}

	private OutboxMessage toOutboxMessage(OrderCancelled event, Instant createdAt) {
		String messageId = messageIdGenerator.generate();
		return pending(
				messageId,
				"OrderCancelled",
				event.orderId().value(),
				payloadSerializer.serialize(new OrderCancelledPayload(
						messageId,
						event.orderId().value(),
						event.customerId().value(),
						toPayloadOrderLines(event.orderLines()),
						event.cancellationReason().name(),
						event.cancelledAt().toString(),
						event.occurredAt().toString()
				)),
				"order.cancelled",
				event.occurredAt(),
				createdAt
		);
	}

	private static OutboxMessage pending(
			String id,
			String eventType,
			String aggregateId,
			String payload,
			String routingKey,
			Instant occurredAt,
			Instant createdAt
	) {
		return OutboxMessage.pending(
				id,
				eventType,
				ORDER_AGGREGATE_TYPE,
				aggregateId,
				payload,
				ORDERING_EVENTS_EXCHANGE,
				routingKey,
				occurredAt,
				createdAt
		);
	}

	private static List<OrderLinePayload> toPayloadOrderLines(List<OrderLine> orderLines) {
		return orderLines.stream()
				.map(orderLine -> new OrderLinePayload(
						orderLine.productId().value(),
						orderLine.quantity().value()
				))
				.toList();
	}

}
