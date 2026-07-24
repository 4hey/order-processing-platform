package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OrderLineTest {

	@Test
	void createsOrderLine() {
		ProductId productId = ProductId.of("product-001");
		Quantity quantity = Quantity.of(2);

		OrderLine orderLine = OrderLine.of(productId, quantity);

		assertThat(orderLine.productId()).isEqualTo(productId);
		assertThat(orderLine.quantity()).isEqualTo(quantity);
	}

	@Test
	void rejectsNullProductId() {
		assertThatThrownBy(() -> OrderLine.of(null, Quantity.of(1)))
				.isInstanceOf(DomainException.class)
				.hasMessage("productId is required");
	}

	@Test
	void rejectsNullQuantity() {
		assertThatThrownBy(() -> OrderLine.of(ProductId.of("product-001"), null))
				.isInstanceOf(DomainException.class)
				.hasMessage("quantity is required");
	}
}
