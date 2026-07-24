package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OrderIdTest {

	@Test
	void createsOrderIdFromStringValue() {
		OrderId orderId = OrderId.of("order-001");

		assertThat(orderId.value()).isEqualTo("order-001");
	}

	@Test
	void rejectsNullValue() {
		assertThatThrownBy(() -> OrderId.of(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsBlankValue() {
		assertThatThrownBy(() -> OrderId.of(" "))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}
}
