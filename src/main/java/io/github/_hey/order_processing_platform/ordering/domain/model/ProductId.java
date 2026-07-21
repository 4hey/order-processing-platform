package io.github._hey.order_processing_platform.ordering.domain.model;

public record ProductId(String value) {

	public ProductId {
		if (value == null || value.isBlank()) {
			throw new DomainException("productId is required");
		}
	}

	public static ProductId of(String value) {
		return new ProductId(value);
	}
}
