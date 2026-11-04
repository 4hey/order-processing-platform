package io.github._hey.order_processing_platform.ordering.application.command;

import java.util.List;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public record CreateOrderCommand(
		String customerId,
		String paymentMethodId,
		List<OrderLineCommand> orderLines
) {

	public CreateOrderCommand {
		validateCustomerId(customerId);
		validatePaymentMethodId(paymentMethodId);
		validateOrderLines(orderLines);
		orderLines = List.copyOf(orderLines);
	}

	public record OrderLineCommand(
			String productId,
			int quantity
	) {

		public OrderLineCommand {
			validateProductId(productId);
		}
	}

	private static void validateCustomerId(String customerId) {
		if (customerId == null) {
			throw new ApplicationException("customerId is required");
		}
	}

	private static void validatePaymentMethodId(String paymentMethodId) {
		if (paymentMethodId == null) {
			throw new ApplicationException("paymentMethodId is required");
		}
	}

	private static void validateOrderLines(List<OrderLineCommand> orderLines) {
		if (orderLines == null || orderLines.isEmpty()) {
			throw new ApplicationException("orderLines is required");
		}
		for (OrderLineCommand orderLine : orderLines) {
			if (orderLine == null) {
				throw new ApplicationException("orderLine is required");
			}
		}
	}

	private static void validateProductId(String productId) {
		if (productId == null) {
			throw new ApplicationException("productId is required");
		}
	}

}
