package io.github._hey.order_processing_platform.inventory.application;

import java.util.List;
import java.util.Objects;

public record InventoryReservationRequest(
		String messageId,
		String orderId,
		List<OrderLine> orderLines
) {

	public InventoryReservationRequest {
		Objects.requireNonNull(messageId, "messageId is required");
		Objects.requireNonNull(orderId, "orderId is required");
		orderLines = List.copyOf(Objects.requireNonNull(orderLines, "orderLines are required"));
	}

	public record OrderLine(String productId) {

		public OrderLine {
			Objects.requireNonNull(productId, "productId is required");
		}
	}
}
