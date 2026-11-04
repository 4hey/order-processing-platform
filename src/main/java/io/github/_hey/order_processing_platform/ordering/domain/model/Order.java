package io.github._hey.order_processing_platform.ordering.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.event.InventoryReservationRequired;
import io.github._hey.order_processing_platform.ordering.domain.event.ItemsReserved;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderCancelled;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderConfirmed;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderReceived;
import io.github._hey.order_processing_platform.ordering.domain.event.PaymentConfirmationRequired;

public class Order {

	private final OrderId orderId;
	private final CustomerId customerId;
	private final PaymentMethodId paymentMethodId;
	private final List<OrderLine> orderLines;
	private OrderStatus status;
	private CancellationReason cancellationReason;
	private final Instant createdAt;
	private Instant statusChangedAt;
	private Instant confirmedAt;
	private Instant cancelledAt;
	private final List<DomainEvent> domainEvents = new ArrayList<>();

	private Order(OrderId orderId, CustomerId customerId, PaymentMethodId paymentMethodId, List<OrderLine> orderLines, Instant createdAt) {
		validateOrderId(orderId);
		validateCustomerId(customerId);
		validatePaymentMethodId(paymentMethodId);
		validateOrderLines(orderLines);
		validateInstant(createdAt, "createdAt");

		this.orderId = orderId;
		this.customerId = customerId;
		this.paymentMethodId = paymentMethodId;
		this.orderLines = List.copyOf(orderLines);
		this.createdAt = createdAt;
		this.statusChangedAt = createdAt;
		this.status = OrderStatus.RECEIVED;
		this.domainEvents.add(new OrderReceived(orderId, customerId, createdAt));
	}

	private Order(
			OrderId orderId,
			CustomerId customerId,
			PaymentMethodId paymentMethodId,
			List<OrderLine> orderLines,
			OrderStatus status,
			CancellationReason cancellationReason,
			Instant createdAt,
			Instant statusChangedAt,
			Instant confirmedAt,
			Instant cancelledAt
	) {
		validateOrderId(orderId);
		validateCustomerId(customerId);
		validatePaymentMethodId(paymentMethodId);
		validateOrderLines(orderLines);
		validateStatus(status);
		validateInstant(createdAt, "createdAt");
		validateInstant(statusChangedAt, "statusChangedAt");
		validateReconstructedState(createdAt, statusChangedAt, status, cancellationReason, confirmedAt, cancelledAt);

		this.orderId = orderId;
		this.customerId = customerId;
		this.paymentMethodId = paymentMethodId;
		this.orderLines = List.copyOf(orderLines);
		this.status = status;
		this.cancellationReason = cancellationReason;
		this.createdAt = createdAt;
		this.statusChangedAt = statusChangedAt;
		this.confirmedAt = confirmedAt;
		this.cancelledAt = cancelledAt;
	}

	public static Order create(OrderId orderId, CustomerId customerId, PaymentMethodId paymentMethodId, List<OrderLine> orderLines, Instant createdAt) {
		return new Order(orderId, customerId, paymentMethodId, orderLines, createdAt);
	}

	public static Order reconstruct(
			OrderId orderId,
			CustomerId customerId,
			PaymentMethodId paymentMethodId,
			List<OrderLine> orderLines,
			OrderStatus status,
			CancellationReason cancellationReason,
			Instant createdAt,
			Instant statusChangedAt,
			Instant confirmedAt,
			Instant cancelledAt
	) {
		return new Order(
				orderId,
				customerId,
				paymentMethodId,
				orderLines,
				status,
				cancellationReason,
				createdAt,
				statusChangedAt,
				confirmedAt,
				cancelledAt
		);
	}

	public void requestInventoryReservation(Instant requestedAt) {
		validateInstant(requestedAt, "requestedAt");
		requireStatus(OrderStatus.RECEIVED, "order must be received");

		this.status = OrderStatus.AWAITING_INVENTORY_RESERVATION;
		this.statusChangedAt = requestedAt;
		this.domainEvents.add(new InventoryReservationRequired(orderId, orderLines, requestedAt));
	}

	public void markItemsReserved(Instant reservedAt) {
		validateInstant(reservedAt, "reservedAt");
		requireStatus(OrderStatus.AWAITING_INVENTORY_RESERVATION, "order must be awaiting inventory reservation");

		this.domainEvents.add(new ItemsReserved(orderId, reservedAt));
		requestPaymentConfirmation(reservedAt);
	}

	private void requestPaymentConfirmation(Instant requestedAt) {
		validateInstant(requestedAt, "requestedAt");
		requireStatus(OrderStatus.AWAITING_INVENTORY_RESERVATION, "order must be awaiting inventory reservation");

		this.status = OrderStatus.AWAITING_PAYMENT_CONFIRMATION;
		this.statusChangedAt = requestedAt;
		this.domainEvents.add(new PaymentConfirmationRequired(orderId, customerId, paymentMethodId, requestedAt));
	}

	public void cancelDueToInventoryShortage(Instant cancelledAt) {
		validateInstant(cancelledAt, "cancelledAt");
		requireStatus(OrderStatus.AWAITING_INVENTORY_RESERVATION, "order must be awaiting inventory reservation");

		cancel(CancellationReason.INVENTORY_SHORTAGE, cancelledAt);
	}

	public void confirmPayment(Instant confirmedAt) {
		validateInstant(confirmedAt, "confirmedAt");
		requireStatus(OrderStatus.AWAITING_PAYMENT_CONFIRMATION, "order must be awaiting payment confirmation");

		this.status = OrderStatus.CONFIRMED;
		this.statusChangedAt = confirmedAt;
		this.confirmedAt = confirmedAt;
		Instant occurredAt = confirmedAt;
		this.domainEvents.add(new OrderConfirmed(orderId, customerId, confirmedAt, occurredAt));
	}

	public void cancelDueToPaymentFailure(Instant cancelledAt) {
		validateInstant(cancelledAt, "cancelledAt");
		requireStatus(OrderStatus.AWAITING_PAYMENT_CONFIRMATION, "order must be awaiting payment confirmation");

		cancel(CancellationReason.PAYMENT_FAILED, cancelledAt);
	}

	public List<DomainEvent> pullDomainEvents() {
		List<DomainEvent> pulledEvents = List.copyOf(domainEvents);
		domainEvents.clear();
		return pulledEvents;
	}

	public OrderId orderId() {
		return orderId;
	}

	public CustomerId customerId() {
		return customerId;
	}

	public PaymentMethodId paymentMethodId() {
		return paymentMethodId;
	}

	public List<OrderLine> orderLines() {
		return orderLines;
	}

	public OrderStatus status() {
		return status;
	}

	public CancellationReason cancellationReason() {
		return cancellationReason;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant statusChangedAt() {
		return statusChangedAt;
	}

	public Instant confirmedAt() {
		return confirmedAt;
	}

	public Instant cancelledAt() {
		return cancelledAt;
	}

	@Override
	public boolean equals(Object object) {
		if (this == object) {
			return true;
		}
		if (!(object instanceof Order order)) {
			return false;
		}
		return Objects.equals(orderId, order.orderId);
	}

	@Override
	public int hashCode() {
		return Objects.hash(orderId);
	}

	private static void validateOrderId(OrderId orderId) {
		if (orderId == null) {
			throw new DomainException("orderId is required");
		}
	}

	private static void validateCustomerId(CustomerId customerId) {
		if (customerId == null) {
			throw new DomainException("customerId is required");
		}
	}

	private static void validatePaymentMethodId(PaymentMethodId paymentMethodId) {
		if (paymentMethodId == null) {
			throw new DomainException("paymentMethodId is required");
		}
	}

	private static void validateOrderLines(List<OrderLine> orderLines) {
		if (orderLines == null || orderLines.isEmpty()) {
			throw new DomainException("order lines are required");
		}
		Set<ProductId> productIds = new HashSet<>();
		for (OrderLine orderLine : orderLines) {
			if (orderLine == null) {
				throw new DomainException("order line is required");
			}
			if (!productIds.add(orderLine.productId())) {
				throw new DomainException("duplicated productId is not allowed");
			}
		}
	}

	private static void validateInstant(Instant instant, String name) {
		if (instant == null) {
			throw new DomainException(name + " is required");
		}
	}

	private static void validateStatus(OrderStatus status) {
		if (status == null) {
			throw new DomainException("status is required");
		}
	}

	private static void validateReconstructedState(
			Instant createdAt,
			Instant statusChangedAt,
			OrderStatus status,
			CancellationReason cancellationReason,
			Instant confirmedAt,
			Instant cancelledAt
	) {
		validateCancellationReason(status, cancellationReason);
		validateConfirmedAt(status, confirmedAt);
		validateCancelledAt(status, cancelledAt);
		validateStatusChangedAt(createdAt, statusChangedAt, status, confirmedAt, cancelledAt);
	}

	private static void validateCancellationReason(OrderStatus status, CancellationReason cancellationReason) {
		if (status == OrderStatus.CANCELLED && cancellationReason == null) {
			throw new DomainException("cancellationReason is required for cancelled order");
		}
		if (status != OrderStatus.CANCELLED && cancellationReason != null) {
			throw new DomainException("cancellationReason is allowed only for cancelled order");
		}
	}

	private static void validateConfirmedAt(OrderStatus status, Instant confirmedAt) {
		if (status == OrderStatus.CONFIRMED && confirmedAt == null) {
			throw new DomainException("confirmedAt is required for confirmed order");
		}
		if (status != OrderStatus.CONFIRMED && confirmedAt != null) {
			throw new DomainException("confirmedAt is allowed only for confirmed order");
		}
	}

	private static void validateCancelledAt(OrderStatus status, Instant cancelledAt) {
		if (status == OrderStatus.CANCELLED && cancelledAt == null) {
			throw new DomainException("cancelledAt is required for cancelled order");
		}
		if (status != OrderStatus.CANCELLED && cancelledAt != null) {
			throw new DomainException("cancelledAt is allowed only for cancelled order");
		}
	}

	private static void validateStatusChangedAt(
			Instant createdAt,
			Instant statusChangedAt,
			OrderStatus status,
			Instant confirmedAt,
			Instant cancelledAt
	) {
		if (statusChangedAt.isBefore(createdAt)) {
			throw new DomainException("statusChangedAt must not be before createdAt");
		}
		if (status == OrderStatus.CONFIRMED && !statusChangedAt.equals(confirmedAt)) {
			throw new DomainException("statusChangedAt must equal confirmedAt for confirmed order");
		}
		if (status == OrderStatus.CANCELLED && !statusChangedAt.equals(cancelledAt)) {
			throw new DomainException("statusChangedAt must equal cancelledAt for cancelled order");
		}
	}

	private void requireStatus(OrderStatus expectedStatus, String message) {
		if (status != expectedStatus) {
			throw new DomainException(message);
		}
	}

	private void cancel(CancellationReason cancellationReason, Instant cancelledAt) {
		this.status = OrderStatus.CANCELLED;
		this.cancellationReason = cancellationReason;
		this.statusChangedAt = cancelledAt;
		this.cancelledAt = cancelledAt;
		Instant occurredAt = cancelledAt;
		this.domainEvents.add(new OrderCancelled(orderId, customerId, orderLines, cancellationReason, cancelledAt, occurredAt));
	}
}
