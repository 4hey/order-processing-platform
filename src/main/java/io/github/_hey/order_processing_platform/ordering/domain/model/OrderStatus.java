package io.github._hey.order_processing_platform.ordering.domain.model;

public enum OrderStatus {
	RECEIVED,
	AWAITING_INVENTORY_RESERVATION,
	AWAITING_PAYMENT_CONFIRMATION,
	CONFIRMED,
	CANCELLED
}
