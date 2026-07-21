package io.github._hey.order_processing_platform.ordering.domain.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

class OrderConfirmedTest {

	private static final OrderId ORDER_ID = OrderId.of("order-001");
	private static final CustomerId CUSTOMER_ID = CustomerId.of("customer-001");
	private static final Instant CONFIRMED_AT = Instant.parse("2026-07-19T01:00:00Z");
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-19T01:00:00Z");

	@Test
	void createsOrderConfirmed() {
		OrderConfirmed event = new OrderConfirmed(ORDER_ID, CUSTOMER_ID, CONFIRMED_AT, OCCURRED_AT);

		assertThat(event.orderId()).isEqualTo(ORDER_ID);
		assertThat(event.customerId()).isEqualTo(CUSTOMER_ID);
		assertThat(event.confirmedAt()).isEqualTo(CONFIRMED_AT);
		assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new OrderConfirmed(null, CUSTOMER_ID, CONFIRMED_AT, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullCustomerId() {
		assertThatThrownBy(() -> new OrderConfirmed(ORDER_ID, null, CONFIRMED_AT, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void rejectsNullConfirmedAt() {
		assertThatThrownBy(() -> new OrderConfirmed(ORDER_ID, CUSTOMER_ID, null, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("confirmedAt is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new OrderConfirmed(ORDER_ID, CUSTOMER_ID, CONFIRMED_AT, null))
				.isInstanceOf(DomainException.class)
				.hasMessage("occurredAt is required");
	}
}
