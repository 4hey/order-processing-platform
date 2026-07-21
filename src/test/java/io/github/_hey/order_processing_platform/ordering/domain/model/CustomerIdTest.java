package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CustomerIdTest {

	@Test
	void createsCustomerIdFromStringValue() {
		CustomerId customerId = CustomerId.of("customer-001");

		assertThat(customerId.value()).isEqualTo("customer-001");
	}

	@Test
	void rejectsNullValue() {
		assertThatThrownBy(() -> CustomerId.of(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void rejectsBlankValue() {
		assertThatThrownBy(() -> CustomerId.of(" "))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
	}
}
