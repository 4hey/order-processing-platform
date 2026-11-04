package io.github._hey.order_processing_platform.ordering.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PaymentMethodIdTest {

	@Test
	void createsPaymentMethodId() {
		assertThat(PaymentMethodId.of("payment-method-001").value()).isEqualTo("payment-method-001");
	}

	@Test
	void rejectsNullValue() {
		assertThatThrownBy(() -> PaymentMethodId.of(null))
				.isInstanceOf(DomainException.class)
				.hasMessage("paymentMethodId is required");
	}

	@Test
	void rejectsBlankValue() {
		assertThatThrownBy(() -> PaymentMethodId.of(" "))
				.isInstanceOf(DomainException.class)
				.hasMessage("paymentMethodId is required");
	}
}
