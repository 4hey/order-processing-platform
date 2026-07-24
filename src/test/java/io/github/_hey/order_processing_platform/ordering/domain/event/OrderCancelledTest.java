package io.github._hey.order_processing_platform.ordering.domain.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.domain.model.CancellationReason;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

class OrderCancelledTest {

	private static final OrderId ORDER_ID = OrderId.of("order-001");
	private static final CustomerId CUSTOMER_ID = CustomerId.of("customer-001");
	private static final OrderLine ORDER_LINE = OrderLine.of(ProductId.of("product-001"), Quantity.of(1));
	private static final Instant CANCELLED_AT = Instant.parse("2026-07-19T01:30:00Z");
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-19T01:30:00Z");

	@Test
	void createsOrderCancelled() {
		List<OrderLine> orderLines = List.of(ORDER_LINE);

		OrderCancelled event = new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				orderLines,
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		);

		assertThat(event.orderId()).isEqualTo(ORDER_ID);
		assertThat(event.customerId()).isEqualTo(CUSTOMER_ID);
		assertThat(event.orderLines()).containsExactly(ORDER_LINE);
		assertThat(event.cancellationReason()).isEqualTo(CancellationReason.PAYMENT_FAILED);
		assertThat(event.cancelledAt()).isEqualTo(CANCELLED_AT);
		assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
	}

	@Test
	void exposesImmutableOrderLines() {
		OrderCancelled event = new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				List.of(ORDER_LINE),
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		);

		assertThatThrownBy(() -> event.orderLines().add(
				OrderLine.of(ProductId.of("product-002"), Quantity.of(1))
		))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new OrderCancelled(
				null,
				CUSTOMER_ID,
				List.of(ORDER_LINE),
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullCustomerId() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				null,
				List.of(ORDER_LINE),
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void rejectsNullOrderLines() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				null,
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order lines are required");
	}

	@Test
	void rejectsEmptyOrderLines() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				List.of(),
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order lines are required");
	}

	@Test
	void rejectsOrderLinesContainingNull() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				Arrays.asList(ORDER_LINE, null),
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order line is required");
	}

	@Test
	void rejectsNullCancellationReason() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				List.of(ORDER_LINE),
				null,
				CANCELLED_AT,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("cancellationReason is required");
	}

	@Test
	void rejectsNullCancelledAt() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				List.of(ORDER_LINE),
				CancellationReason.PAYMENT_FAILED,
				null,
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("cancelledAt is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new OrderCancelled(
				ORDER_ID,
				CUSTOMER_ID,
				List.of(ORDER_LINE),
				CancellationReason.PAYMENT_FAILED,
				CANCELLED_AT,
				null
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("occurredAt is required");
	}
}
