package io.github._hey.order_processing_platform.payment.application;

import java.util.Objects;

public record PaymentConfirmationRequest(
		String messageId,
		String orderId,
		String customerId,
		String paymentMethodId
) {

	public PaymentConfirmationRequest {
		Objects.requireNonNull(messageId, "messageId is required");
		Objects.requireNonNull(orderId, "orderId is required");
		Objects.requireNonNull(customerId, "customerId is required");
		Objects.requireNonNull(paymentMethodId, "paymentMethodId is required");
	}

}
