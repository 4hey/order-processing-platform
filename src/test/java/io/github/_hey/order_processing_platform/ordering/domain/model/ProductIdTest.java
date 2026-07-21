package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ProductIdTest {

	@Test
	void createsProductIdFromStringValue() {
		ProductId productId = ProductId.of("product-001");

		assertThat(productId.value()).isEqualTo("product-001");
	}

	@Test
	void rejectsNullValue() {
		assertThatThrownBy(() -> ProductId.of(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("productId is required");
	}

	@Test
	void rejectsBlankValue() {
		assertThatThrownBy(() -> ProductId.of(" "))
				.isInstanceOf(DomainException.class)
				.hasMessage("productId is required");
	}
}
