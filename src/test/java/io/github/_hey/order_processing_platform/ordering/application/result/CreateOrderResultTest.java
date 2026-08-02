package io.github._hey.order_processing_platform.ordering.application.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class CreateOrderResultTest {

	@Test
	void createsCreateOrderResult() {
		CreateOrderResult result = new CreateOrderResult("order-001", "AWAITING_INVENTORY_RESERVATION");

		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.status()).isEqualTo("AWAITING_INVENTORY_RESERVATION");
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new CreateOrderResult(null, "AWAITING_INVENTORY_RESERVATION"))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsBlankOrderId() {
		assertThatThrownBy(() -> new CreateOrderResult(" ", "AWAITING_INVENTORY_RESERVATION"))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullStatus() {
		assertThatThrownBy(() -> new CreateOrderResult("order-001", null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("status is required");
	}

	@Test
	void rejectsBlankStatus() {
		assertThatThrownBy(() -> new CreateOrderResult("order-001", " "))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("status is required");
	}
}
