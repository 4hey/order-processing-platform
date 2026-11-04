package io.github._hey.order_processing_platform.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PaymentConfirmationRequestTest {

	@Test
	void createsRequest() {
		PaymentConfirmationRequest request = new PaymentConfirmationRequest(
				"message-001",
				"order-001",
				"customer-001",
				"payment-method-001"
		);

		assertThat(request.messageId()).isEqualTo("message-001");
		assertThat(request.orderId()).isEqualTo("order-001");
		assertThat(request.customerId()).isEqualTo("customer-001");
		assertThat(request.paymentMethodId()).isEqualTo("payment-method-001");
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequest(null, "order-001", "customer-001", "payment-method-001"))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequest("message-001", null, "customer-001", "payment-method-001"))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullCustomerId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequest("message-001", "order-001", null, "payment-method-001"))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void rejectsNullPaymentMethodId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequest("message-001", "order-001", "customer-001", null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("paymentMethodId is required");
	}
}
