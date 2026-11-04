package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.event.InventoryReservationRequired;
import io.github._hey.order_processing_platform.ordering.domain.event.ItemsReserved;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderCancelled;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderConfirmed;
import io.github._hey.order_processing_platform.ordering.domain.event.OrderReceived;
import io.github._hey.order_processing_platform.ordering.domain.event.PaymentConfirmationRequired;

class OrderTest {

	private static final Instant CREATED_AT = Instant.parse("2026-07-19T00:00:00Z");
	private static final Instant BEFORE_CREATED_AT = Instant.parse("2026-07-18T23:59:59Z");
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-19T00:30:00Z");
	private static final Instant CONFIRMED_AT = Instant.parse("2026-07-19T01:00:00Z");
	private static final Instant CANCELLED_AT = Instant.parse("2026-07-19T01:30:00Z");

	@Test
	void acceptsOrderAndPublishesOrderReceived() {
		OrderId orderId = OrderId.of("order-001");
		CustomerId customerId = CustomerId.of("customer-001");
		PaymentMethodId paymentMethodId = PaymentMethodId.of("payment-method-001");
		OrderLine orderLine = OrderLine.of(ProductId.of("product-001"), Quantity.of(2));

		Order order = Order.create(orderId, customerId, paymentMethodId, List.of(orderLine), CREATED_AT);

		assertThat(order.orderId()).isEqualTo(orderId);
		assertThat(order.customerId()).isEqualTo(customerId);
		assertThat(order.paymentMethodId()).isEqualTo(paymentMethodId);
		assertThat(order.orderLines()).containsExactly(orderLine);
		assertThat(order.status()).isEqualTo(OrderStatus.RECEIVED);
		assertThat(order.cancellationReason()).isNull();
		assertThat(order.createdAt()).isEqualTo(CREATED_AT);
		assertThat(order.statusChangedAt()).isEqualTo(CREATED_AT);
		assertThat(order.confirmedAt()).isNull();
		assertThat(order.cancelledAt()).isNull();
		assertThat(order.pullDomainEvents())
				.singleElement()
				.isInstanceOfSatisfying(OrderReceived.class, event -> {
					assertThat(event.orderId()).isEqualTo(orderId);
					assertThat(event.customerId()).isEqualTo(customerId);
					assertThat(event.occurredAt()).isEqualTo(CREATED_AT);
				});
	}

	@Test
	void acceptedOrderRequiresInventoryReservation() {
		Order order = receivedOrderWithoutPendingEvents();

		order.requestInventoryReservation(OCCURRED_AT);

		assertThat(order.status()).isEqualTo(OrderStatus.AWAITING_INVENTORY_RESERVATION);
		assertThat(order.statusChangedAt()).isEqualTo(OCCURRED_AT);
		assertThat(order.pullDomainEvents())
				.singleElement()
				.isInstanceOfSatisfying(InventoryReservationRequired.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.orderLines()).isEqualTo(order.orderLines());
					assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
				});
	}

	@Test
	void inventoryReservationRequestRequiresRequestedAt() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThatThrownBy(() -> order.requestInventoryReservation(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("requestedAt is required");
	}

	@Test
	void onlyAcceptedOrderCanRequireInventoryReservation() {
		Order order = orderAwaitingInventoryReservation();

		assertThatThrownBy(() -> order.requestInventoryReservation(OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be received");
	}

	@Test
	void itemsReservationSuccessMakesPaymentConfirmationRequired() {
		Order order = orderAwaitingInventoryReservation();

		order.markItemsReserved(OCCURRED_AT);

		assertThat(order.status()).isEqualTo(OrderStatus.AWAITING_PAYMENT_CONFIRMATION);
		assertThat(order.statusChangedAt()).isEqualTo(OCCURRED_AT);
		List<DomainEvent> events = order.pullDomainEvents();
		assertThat(events).hasExactlyElementsOfTypes(ItemsReserved.class, PaymentConfirmationRequired.class);
		assertThat(events.get(0))
				.isInstanceOfSatisfying(ItemsReserved.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
				});
		assertThat(events.get(1))
				.isInstanceOfSatisfying(PaymentConfirmationRequired.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.customerId()).isEqualTo(order.customerId());
					assertThat(event.paymentMethodId()).isEqualTo(order.paymentMethodId());
					assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
				});
	}

	@Test
	void itemsReservationSuccessRequiresReservedAt() {
		Order order = orderAwaitingInventoryReservation();

		assertThatThrownBy(() -> order.markItemsReserved(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("reservedAt is required");
	}

	@Test
	void itemsReservationSuccessCanOnlyBeAppliedWhileAwaitingInventoryReservation() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThatThrownBy(() -> order.markItemsReserved(OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting inventory reservation");
	}

	@Test
	void itemsReservationFailureCancelsWholeOrderDueToInventoryShortage() {
		Order order = orderAwaitingInventoryReservation();

		order.cancelDueToInventoryShortage(CANCELLED_AT);

		assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(order.cancellationReason()).isEqualTo(CancellationReason.INVENTORY_SHORTAGE);
		assertThat(order.statusChangedAt()).isEqualTo(CANCELLED_AT);
		assertThat(order.cancelledAt()).isEqualTo(CANCELLED_AT);
		assertThat(order.pullDomainEvents())
				.singleElement()
				.isInstanceOfSatisfying(OrderCancelled.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.customerId()).isEqualTo(order.customerId());
					assertThat(event.orderLines()).isEqualTo(order.orderLines());
					assertThat(event.cancellationReason()).isEqualTo(CancellationReason.INVENTORY_SHORTAGE);
					assertThat(event.cancelledAt()).isEqualTo(CANCELLED_AT);
					assertThat(event.occurredAt()).isEqualTo(CANCELLED_AT);
				});
	}

	@Test
	void inventoryShortageCancellationRequiresCancelledAt() {
		Order order = orderAwaitingInventoryReservation();

		assertThatThrownBy(() -> order.cancelDueToInventoryShortage(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("cancelledAt is required");
	}

	@Test
	void itemsReservationFailureCanOnlyBeAppliedWhileAwaitingInventoryReservation() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThatThrownBy(() -> order.cancelDueToInventoryShortage(CANCELLED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting inventory reservation");
	}

	@Test
	void itemsReservationSuccessCannotBeAppliedAfterInventoryShortageCancellation() {
		Order order = orderAwaitingInventoryReservation();
		order.cancelDueToInventoryShortage(CANCELLED_AT);
		order.pullDomainEvents();

		assertThatThrownBy(() -> order.markItemsReserved(OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting inventory reservation");
		assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(order.cancellationReason()).isEqualTo(CancellationReason.INVENTORY_SHORTAGE);
		assertThat(order.statusChangedAt()).isEqualTo(CANCELLED_AT);
		assertThat(order.cancelledAt()).isEqualTo(CANCELLED_AT);
		assertThat(order.pullDomainEvents()).isEmpty();
	}

	@Test
	void paymentConfirmationSuccessConfirmsOrder() {
		Order order = orderAwaitingPaymentConfirmation();

		order.confirmPayment(CONFIRMED_AT);

		assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED);
		assertThat(order.statusChangedAt()).isEqualTo(CONFIRMED_AT);
		assertThat(order.confirmedAt()).isEqualTo(CONFIRMED_AT);
		assertThat(order.pullDomainEvents())
				.singleElement()
				.isInstanceOfSatisfying(OrderConfirmed.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.customerId()).isEqualTo(order.customerId());
					assertThat(event.confirmedAt()).isEqualTo(CONFIRMED_AT);
					assertThat(event.occurredAt()).isEqualTo(CONFIRMED_AT);
				});
	}

	@Test
	void paymentConfirmationSuccessRequiresConfirmedAt() {
		Order order = orderAwaitingPaymentConfirmation();

		assertThatThrownBy(() -> order.confirmPayment(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("confirmedAt is required");
	}

	@Test
	void paymentConfirmationSuccessCanOnlyBeAppliedWhileAwaitingPaymentConfirmation() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThatThrownBy(() -> order.confirmPayment(CONFIRMED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting payment confirmation");
	}

	@Test
	void confirmedOrderCannotBeConfirmedAgain() {
		Order order = orderAwaitingPaymentConfirmation();
		order.confirmPayment(CONFIRMED_AT);

		assertThatThrownBy(() -> order.confirmPayment(CONFIRMED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting payment confirmation");
	}

	@Test
	void paymentConfirmationFailureCancelsOrder() {
		Order order = orderAwaitingPaymentConfirmation();

		order.cancelDueToPaymentFailure(CANCELLED_AT);

		assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(order.cancellationReason()).isEqualTo(CancellationReason.PAYMENT_FAILED);
		assertThat(order.statusChangedAt()).isEqualTo(CANCELLED_AT);
		assertThat(order.cancelledAt()).isEqualTo(CANCELLED_AT);
		assertThat(order.pullDomainEvents())
				.singleElement()
				.isInstanceOfSatisfying(OrderCancelled.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.customerId()).isEqualTo(order.customerId());
					assertThat(event.orderLines()).isEqualTo(order.orderLines());
					assertThat(event.cancellationReason()).isEqualTo(CancellationReason.PAYMENT_FAILED);
					assertThat(event.cancelledAt()).isEqualTo(CANCELLED_AT);
					assertThat(event.occurredAt()).isEqualTo(CANCELLED_AT);
				});
	}

	@Test
	void paymentConfirmationFailureRequiresCancelledAt() {
		Order order = orderAwaitingPaymentConfirmation();

		assertThatThrownBy(() -> order.cancelDueToPaymentFailure(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("cancelledAt is required");
	}

	@Test
	void paymentConfirmationFailureCanOnlyBeAppliedWhileAwaitingPaymentConfirmation() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThatThrownBy(() -> order.cancelDueToPaymentFailure(CANCELLED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting payment confirmation");
	}

	@Test
	void confirmedOrderCannotBeCancelledByPaymentConfirmationFailure() {
		Order order = orderAwaitingPaymentConfirmation();
		order.confirmPayment(CONFIRMED_AT);

		assertThatThrownBy(() -> order.cancelDueToPaymentFailure(CANCELLED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order must be awaiting payment confirmation");
	}

	@Test
	void orderRequiresOrderLines() {
		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				null,
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order lines are required");
	}

	@Test
	void orderRequiresAtLeastOneOrderLine() {
		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(),
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order lines are required");
	}

	@Test
	void orderLinesCannotContainNull() {
		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				Arrays.asList(OrderLine.of(ProductId.of("product-001"), Quantity.of(1)), null),
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order line is required");
	}

	@Test
	void orderCannotHaveDuplicatedProductOrderLines() {
		ProductId productId = ProductId.of("product-001");

		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(productId, Quantity.of(1)), OrderLine.of(productId, Quantity.of(2))),
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("duplicated productId is not allowed");
	}

	@Test
	void orderRequiresOrderId() {
		assertThatThrownBy(() -> Order.create(
				null,
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void orderRequiresCustomerId() {
		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				null,
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void orderRequiresPaymentMethodId() {
		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				null,
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				CREATED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("paymentMethodId is required");
	}

	@Test
	void orderRequiresCreatedAt() {
		assertThatThrownBy(() -> Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("createdAt is required");
	}

	@Test
	void reconstructsOrderWithoutPublishingDomainEvents() {
		OrderId orderId = OrderId.of("order-001");
		CustomerId customerId = CustomerId.of("customer-001");
		PaymentMethodId paymentMethodId = PaymentMethodId.of("payment-method-001");
		OrderLine orderLine = OrderLine.of(ProductId.of("product-001"), Quantity.of(1));

		Order order = Order.reconstruct(
				orderId,
				customerId,
				paymentMethodId,
				List.of(orderLine),
				OrderStatus.CONFIRMED,
				null,
				CREATED_AT,
				CONFIRMED_AT,
				CONFIRMED_AT,
				null
		);

		assertThat(order.orderId()).isEqualTo(orderId);
		assertThat(order.customerId()).isEqualTo(customerId);
		assertThat(order.paymentMethodId()).isEqualTo(paymentMethodId);
		assertThat(order.orderLines()).containsExactly(orderLine);
		assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED);
		assertThat(order.cancellationReason()).isNull();
		assertThat(order.createdAt()).isEqualTo(CREATED_AT);
		assertThat(order.statusChangedAt()).isEqualTo(CONFIRMED_AT);
		assertThat(order.confirmedAt()).isEqualTo(CONFIRMED_AT);
		assertThat(order.cancelledAt()).isNull();
		assertThat(order.pullDomainEvents()).isEmpty();
	}

	@Test
	void reconstructRequiresStatus() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				null,
				null,
				CREATED_AT,
				CREATED_AT,
				null,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("status is required");
	}

	@Test
	void reconstructRequiresPaymentMethodId() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				null,
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.RECEIVED,
				null,
				CREATED_AT,
				CREATED_AT,
				null,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("paymentMethodId is required");
	}

	@Test
	void reconstructRequiresStatusChangedAt() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.RECEIVED,
				null,
				CREATED_AT,
				null,
				null,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("statusChangedAt is required");
	}

	@Test
	void reconstructedCancelledOrderRequiresCancellationReason() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.CANCELLED,
				null,
				CREATED_AT,
				CANCELLED_AT,
				null,
				CANCELLED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("cancellationReason is required for cancelled order");
	}

	@Test
	void reconstructedConfirmedOrderRequiresConfirmedAt() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.CONFIRMED,
				null,
				CREATED_AT,
				CONFIRMED_AT,
				null,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("confirmedAt is required for confirmed order");
	}

	@Test
	void reconstructedOrderRequiresStatusChangedAtNotBeforeCreatedAt() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.RECEIVED,
				null,
				CREATED_AT,
				BEFORE_CREATED_AT,
				null,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("statusChangedAt must not be before createdAt");
	}

	@Test
	void reconstructedConfirmedOrderRequiresStatusChangedAtEqualConfirmedAt() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.CONFIRMED,
				null,
				CREATED_AT,
				OCCURRED_AT,
				CONFIRMED_AT,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("statusChangedAt must equal confirmedAt for confirmed order");
	}

	@Test
	void reconstructedCancelledOrderRequiresStatusChangedAtEqualCancelledAt() {
		assertThatThrownBy(() -> Order.reconstruct(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				OrderStatus.CANCELLED,
				CancellationReason.PAYMENT_FAILED,
				CREATED_AT,
				OCCURRED_AT,
				null,
				CANCELLED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("statusChangedAt must equal cancelledAt for cancelled order");
	}

	@Test
	void orderLinesCannotBeChangedAfterOrderCreation() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThatThrownBy(() -> order.orderLines().add(OrderLine.of(ProductId.of("product-002"), Quantity.of(1))))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void publishedDomainEventsArePulledOnlyOnce() {
		Order order = orderAwaitingPaymentConfirmation();
		order.confirmPayment(CONFIRMED_AT);

		List<DomainEvent> events = order.pullDomainEvents();

		assertThat(events)
				.singleElement()
				.isInstanceOfSatisfying(OrderConfirmed.class, event -> {
					assertThat(event.orderId()).isEqualTo(order.orderId());
					assertThat(event.customerId()).isEqualTo(order.customerId());
					assertThat(event.confirmedAt()).isEqualTo(CONFIRMED_AT);
					assertThat(event.occurredAt()).isEqualTo(CONFIRMED_AT);
				});
		assertThat(order.pullDomainEvents()).isEmpty();
	}

	@Test
	void orderIsSameAsItself() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThat(order).isEqualTo(order);
	}

	@Test
	void ordersWithSameOrderIdAreSameOrder() {
		Order order = receivedOrderWithoutPendingEvents();
		Order sameOrderId = Order.create(
				order.orderId(),
				CustomerId.of("customer-002"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-002"), Quantity.of(1))),
				CREATED_AT
		);

		assertThat(order).isEqualTo(sameOrderId);
		assertThat(order).hasSameHashCodeAs(sameOrderId);
	}

	@Test
	void ordersWithDifferentOrderIdAreDifferentOrders() {
		Order order = receivedOrderWithoutPendingEvents();
		Order differentOrderId = Order.create(
				OrderId.of("order-002"),
				order.customerId(),
				PaymentMethodId.of("payment-method-001"),
				order.orderLines(),
				CREATED_AT
		);

		assertThat(order).isNotEqualTo(differentOrderId);
	}

	@Test
	void orderIsDifferentFromOtherType() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThat(order).isNotEqualTo("order-001");
	}

	@Test
	void orderIsDifferentFromNull() {
		Order order = receivedOrderWithoutPendingEvents();

		assertThat(order).isNotEqualTo(null);
	}

	private static Order orderAwaitingInventoryReservation() {
		Order order = receivedOrderWithoutPendingEvents();
		order.requestInventoryReservation(OCCURRED_AT);
		order.pullDomainEvents();
		return order;
	}

	private static Order orderAwaitingPaymentConfirmation() {
		Order order = orderAwaitingInventoryReservation();
		order.markItemsReserved(OCCURRED_AT);
		order.pullDomainEvents();
		return order;
	}

	private static Order receivedOrderWithoutPendingEvents() {
		Order order = Order.create(
				OrderId.of("order-001"),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				CREATED_AT
		);
		order.pullDomainEvents();
		return order;
	}
}
