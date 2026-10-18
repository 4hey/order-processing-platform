package io.github._hey.order_processing_platform.inventory.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

public class InventoryReservationSimulator {

	private static final String RESULT_MESSAGE_ID_PREFIX = "inventory-reservation-result:";

	private final Set<String> unavailableProductIds;
	private final Clock clock;

	public InventoryReservationSimulator(Set<String> unavailableProductIds, Clock clock) {
		this.unavailableProductIds = Set.copyOf(Objects.requireNonNull(
				unavailableProductIds,
				"unavailableProductIds are required"
		));
		this.clock = Objects.requireNonNull(clock, "clock is required");
	}

	public InventoryReservationResult reserve(InventoryReservationRequest request) {
		Objects.requireNonNull(request, "request is required");
		boolean succeeded = request.orderLines().stream()
				.map(InventoryReservationRequest.OrderLine::productId)
				.noneMatch(unavailableProductIds::contains);
		return new InventoryReservationResult(
				RESULT_MESSAGE_ID_PREFIX + request.messageId(),
				request.orderId(),
				succeeded,
				Instant.now(clock)
		);
	}
}
