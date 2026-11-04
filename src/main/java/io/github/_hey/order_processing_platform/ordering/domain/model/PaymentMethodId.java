package io.github._hey.order_processing_platform.ordering.domain.model;

public record PaymentMethodId(String value) {

	public PaymentMethodId {
		if (value == null || value.isBlank()) {
			throw new DomainException("paymentMethodId is required");
		}
	}

	public static PaymentMethodId of(String value) {
		return new PaymentMethodId(value);
	}
}
