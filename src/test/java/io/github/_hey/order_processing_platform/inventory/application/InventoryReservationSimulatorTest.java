package io.github._hey.order_processing_platform.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class InventoryReservationSimulatorTest {

	private static final Instant RESULT_OCCURRED_AT = Instant.parse("2026-07-27T10:01:00Z");

	@Test
	void succeedsWhenAllProductsAreAvailable() {
		InventoryReservationSimulator simulator = simulator(Set.of("product-unavailable"));

		InventoryReservationResult result = simulator.reserve(request(
				"request-001",
				new InventoryReservationRequest.OrderLine("product-available")
		));

		assertThat(result.messageId()).isEqualTo("inventory-reservation-result:request-001");
		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.succeeded()).isTrue();
		assertThat(result.occurredAt()).isEqualTo(RESULT_OCCURRED_AT);
	}

	@Test
	void failsWhenProductIsUnavailable() {
		InventoryReservationSimulator simulator = simulator(Set.of("product-unavailable"));

		InventoryReservationResult result = simulator.reserve(request(
				"request-001",
				new InventoryReservationRequest.OrderLine("product-unavailable")
		));

		assertThat(result.messageId()).isEqualTo("inventory-reservation-result:request-001");
		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.succeeded()).isFalse();
		assertThat(result.occurredAt()).isEqualTo(RESULT_OCCURRED_AT);
	}

	@Test
	void failsWhenAnyProductAmongMultipleOrderLinesIsUnavailable() {
		InventoryReservationSimulator simulator = simulator(Set.of("product-unavailable"));

		InventoryReservationResult result = simulator.reserve(request(
				"request-001",
				new InventoryReservationRequest.OrderLine("product-available"),
				new InventoryReservationRequest.OrderLine("product-unavailable")
		));

		assertThat(result.messageId()).isEqualTo("inventory-reservation-result:request-001");
		assertThat(result.orderId()).isEqualTo("order-001");
		assertThat(result.succeeded()).isFalse();
		assertThat(result.occurredAt()).isEqualTo(RESULT_OCCURRED_AT);
	}

	@Test
	void generatesSameResultMessageIdFromSameRequestMessageId() {
		InventoryReservationSimulator simulator = simulator(Set.of());
		InventoryReservationRequest request = request(
				"request-001",
				new InventoryReservationRequest.OrderLine("product-available")
		);

		InventoryReservationResult firstResult = simulator.reserve(request);
		InventoryReservationResult secondResult = simulator.reserve(request);

		assertThat(firstResult.messageId())
				.isEqualTo("inventory-reservation-result:request-001")
				.isEqualTo(secondResult.messageId());
	}

	@Test
	void rejectsNullUnavailableProductIds() {
		assertThatThrownBy(() -> new InventoryReservationSimulator(
				null,
				Clock.fixed(RESULT_OCCURRED_AT, ZoneOffset.UTC)
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("unavailableProductIds are required");
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new InventoryReservationSimulator(Set.of(), null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsNullRequest() {
		InventoryReservationSimulator simulator = simulator(Set.of());

		assertThatThrownBy(() -> simulator.reserve(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("request is required");
	}

	private static InventoryReservationSimulator simulator(Set<String> unavailableProductIds) {
		return new InventoryReservationSimulator(
				unavailableProductIds,
				Clock.fixed(RESULT_OCCURRED_AT, ZoneOffset.UTC)
		);
	}

	private static InventoryReservationRequest request(
			String messageId,
			InventoryReservationRequest.OrderLine... orderLines
	) {
		return new InventoryReservationRequest(
				messageId,
				"order-001",
				List.of(orderLines)
		);
	}
}
