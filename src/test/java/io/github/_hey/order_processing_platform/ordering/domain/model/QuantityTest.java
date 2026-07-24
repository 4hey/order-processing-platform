package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class QuantityTest {

	@Test
	void createsQuantity() {
		Quantity quantity = Quantity.of(1);

		assertThat(quantity.value()).isEqualTo(1);
	}

	@Test
	void rejectsZero() {
		assertThatThrownBy(() -> Quantity.of(0))
				.isInstanceOf(DomainException.class)
				.hasMessage("quantity must be greater than or equal to 1");
	}

	@Test
	void rejectsNegativeValue() {
		assertThatThrownBy(() -> Quantity.of(-1))
				.isInstanceOf(DomainException.class)
				.hasMessage("quantity must be greater than or equal to 1");
	}
}
