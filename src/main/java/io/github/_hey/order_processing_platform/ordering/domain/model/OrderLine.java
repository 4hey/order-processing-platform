package io.github._hey.order_processing_platform.ordering.domain.model;

public record OrderLine(ProductId productId, Quantity quantity) {

	public OrderLine {
		if (productId == null) {
			throw new DomainException("productId is required");
		}
		if (quantity == null) {
			throw new DomainException("quantity is required");
		}
	}

	public static OrderLine of(ProductId productId, Quantity quantity) {
		return new OrderLine(productId, quantity);
	}
}
