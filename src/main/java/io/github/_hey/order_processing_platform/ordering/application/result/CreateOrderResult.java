package io.github._hey.order_processing_platform.ordering.application.result;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public record CreateOrderResult(
		String orderId,
		String status
) {

	public CreateOrderResult {
		validateOrderId(orderId);
		validateStatus(status);
	}

	private static void validateOrderId(String orderId) {
		if (orderId == null || orderId.isBlank()) {
			throw new ApplicationException("orderId is required");
		}
	}

	private static void validateStatus(String status) {
		if (status == null || status.isBlank()) {
			throw new ApplicationException("status is required");
		}
	}
}
