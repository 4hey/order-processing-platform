package io.github._hey.order_processing_platform.ordering.domain.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

class InventoryReservationRequiredTest {

	private static final OrderId ORDER_ID = OrderId.of("order-001");
	private static final OrderLine ORDER_LINE = OrderLine.of(ProductId.of("product-001"), Quantity.of(1));
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-19T00:30:00Z");

	@Test
	void createsInventoryReservationRequired() {
		List<OrderLine> orderLines = List.of(ORDER_LINE);

		InventoryReservationRequired event = new InventoryReservationRequired(ORDER_ID, orderLines, OCCURRED_AT);

		assertThat(event.orderId()).isEqualTo(ORDER_ID);
		assertThat(event.orderLines()).containsExactly(ORDER_LINE);
		assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
	}

	@Test
	void exposesImmutableOrderLines() {
		InventoryReservationRequired event = new InventoryReservationRequired(ORDER_ID, List.of(ORDER_LINE), OCCURRED_AT);

		assertThatThrownBy(() -> event.orderLines().add(
				OrderLine.of(ProductId.of("product-002"), Quantity.of(1))
		))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new InventoryReservationRequired(null, List.of(ORDER_LINE), OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullOrderLines() {
		assertThatThrownBy(() -> new InventoryReservationRequired(ORDER_ID, null, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order lines are required");
	}

	@Test
	void rejectsEmptyOrderLines() {
		assertThatThrownBy(() -> new InventoryReservationRequired(ORDER_ID, List.of(), OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("order lines are required");
	}

	@Test
	void rejectsOrderLinesContainingNull() {
		assertThatThrownBy(() -> new InventoryReservationRequired(
				ORDER_ID,
				Arrays.asList(ORDER_LINE, null),
				OCCURRED_AT
		))
				.isInstanceOf(DomainException.class)
				.hasMessage("order line is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new InventoryReservationRequired(ORDER_ID, List.of(ORDER_LINE), null))
				.isInstanceOf(DomainException.class)
				.hasMessage("occurredAt is required");
	}
}
