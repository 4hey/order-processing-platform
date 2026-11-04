package io.github._hey.order_processing_platform.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import org.junit.jupiter.api.Test;

class PaymentConfirmationSimulatorTest {

	private static final Instant RESULT_OCCURRED_AT = Instant.parse("2026-07-27T10:01:00Z");

	@Test
	void succeedsWhenCustomerIsNotFailed() {
		PaymentConfirmationSimulator simulator = simulator(Set.of("customer-failed"));

		PaymentConfirmationResult result = simulator.confirm(request("customer-available"));

		assertThat(result.messageId()).isEqualTo("payment-confirmation-result:request-001");
		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.succeeded()).isTrue();
		assertThat(result.occurredAt()).isEqualTo(RESULT_OCCURRED_AT);
	}

	@Test
	void failsWhenCustomerIsFailed() {
		PaymentConfirmationSimulator simulator = simulator(Set.of("customer-failed"));

		PaymentConfirmationResult result = simulator.confirm(request("customer-failed"));

		assertThat(result.messageId()).isEqualTo("payment-confirmation-result:request-001");
		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.succeeded()).isFalse();
		assertThat(result.occurredAt()).isEqualTo(RESULT_OCCURRED_AT);
	}

	@Test
	void generatesSameResultMessageIdFromSameRequestMessageId() {
		PaymentConfirmationSimulator simulator = simulator(Set.of());
		PaymentConfirmationRequest request = request("customer-available");

		PaymentConfirmationResult firstResult = simulator.confirm(request);
		PaymentConfirmationResult secondResult = simulator.confirm(request);

		assertThat(firstResult.messageId())
				.isEqualTo("payment-confirmation-result:request-001")
				.isEqualTo(secondResult.messageId());
	}

	@Test
	void rejectsNullFailedCustomerIds() {
		assertThatThrownBy(() -> new PaymentConfirmationSimulator(
				null,
				Clock.fixed(RESULT_OCCURRED_AT, ZoneOffset.UTC)
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("failedCustomerIds are required");
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new PaymentConfirmationSimulator(Set.of(), null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsNullRequest() {
		PaymentConfirmationSimulator simulator = simulator(Set.of());

		assertThatThrownBy(() -> simulator.confirm(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("request is required");
	}

	private static PaymentConfirmationSimulator simulator(Set<String> failedCustomerIds) {
		return new PaymentConfirmationSimulator(
				failedCustomerIds,
				Clock.fixed(RESULT_OCCURRED_AT, ZoneOffset.UTC)
		);
	}

	private static PaymentConfirmationRequest request(String customerId) {
		return new PaymentConfirmationRequest("request-001", "order-001", customerId, "payment-method-001");
	}
}
