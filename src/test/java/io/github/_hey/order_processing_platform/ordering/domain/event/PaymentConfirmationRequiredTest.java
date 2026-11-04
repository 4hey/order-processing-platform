package io.github._hey.order_processing_platform.ordering.domain.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;

class PaymentConfirmationRequiredTest {

	private static final OrderId ORDER_ID = OrderId.of("order-001");
	private static final CustomerId CUSTOMER_ID = CustomerId.of("customer-001");
	private static final PaymentMethodId PAYMENT_METHOD_ID = PaymentMethodId.of("payment-method-001");
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-19T00:30:00Z");

	@Test
	void createsPaymentConfirmationRequired() {
		PaymentConfirmationRequired event = new PaymentConfirmationRequired(ORDER_ID, CUSTOMER_ID, PAYMENT_METHOD_ID, OCCURRED_AT);

		assertThat(event.orderId()).isEqualTo(ORDER_ID);
		assertThat(event.customerId()).isEqualTo(CUSTOMER_ID);
		assertThat(event.paymentMethodId()).isEqualTo(PAYMENT_METHOD_ID);
		assertThat(event.occurredAt()).isEqualTo(OCCURRED_AT);
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequired(null, CUSTOMER_ID, PAYMENT_METHOD_ID, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullCustomerId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequired(ORDER_ID, null, PAYMENT_METHOD_ID, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void rejectsNullOccurredAt() {
		assertThatThrownBy(() -> new PaymentConfirmationRequired(ORDER_ID, CUSTOMER_ID, PAYMENT_METHOD_ID, null))
				.isInstanceOf(DomainException.class)
				.hasMessage("occurredAt is required");
	}

	@Test
	void rejectsNullPaymentMethodId() {
		assertThatThrownBy(() -> new PaymentConfirmationRequired(ORDER_ID, CUSTOMER_ID, null, OCCURRED_AT))
				.isInstanceOf(DomainException.class)
				.hasMessage("paymentMethodId is required");
	}
}
