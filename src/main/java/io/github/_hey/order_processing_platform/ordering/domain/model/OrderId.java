package io.github._hey.order_processing_platform.ordering.domain.model;

public record OrderId(String value) {

	public OrderId {
		if (value == null || value.isBlank()) {
			throw new DomainException("orderId is required");
		}
	}

	public static OrderId of(String value) {
		return new OrderId(value);
	}
}
