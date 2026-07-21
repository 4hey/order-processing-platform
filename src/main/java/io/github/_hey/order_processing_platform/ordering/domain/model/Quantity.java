package io.github._hey.order_processing_platform.ordering.domain.model;

public record Quantity(int value) {

	public Quantity {
		if (value < 1) {
			throw new DomainException("quantity must be greater than or equal to 1");
		}
	}

	public static Quantity of(int value) {
		return new Quantity(value);
	}
}
