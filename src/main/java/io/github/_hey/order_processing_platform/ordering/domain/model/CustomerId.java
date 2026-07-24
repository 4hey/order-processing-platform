package io.github._hey.order_processing_platform.ordering.domain.model;

public record CustomerId(String value) {

	public CustomerId {
		if (value == null || value.isBlank()) {
			throw new DomainException("customerId is required");
		}
	}

	public static CustomerId of(String value) {
		return new CustomerId(value);
	}
}
