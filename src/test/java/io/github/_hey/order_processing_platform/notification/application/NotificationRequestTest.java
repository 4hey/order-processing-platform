package io.github._hey.order_processing_platform.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class NotificationRequestTest {

	@Test
	void createsRequest() {
		NotificationRequest request = new NotificationRequest(
				"message-001", "order-001", "customer-001", NotificationType.ORDER_CONFIRMED
		);

		assertThat(request.messageId()).isEqualTo("message-001");
		assertThat(request.orderId()).isEqualTo("order-001");
		assertThat(request.customerId()).isEqualTo("customer-001");
		assertThat(request.notificationType()).isEqualTo(NotificationType.ORDER_CONFIRMED);
	}

	@Test
	void rejectsNullRequiredValues() {
		assertThatThrownBy(() -> new NotificationRequest(null, "order-001", "customer-001", NotificationType.ORDER_CONFIRMED))
				.isInstanceOf(NullPointerException.class).hasMessage("messageId is required");
		assertThatThrownBy(() -> new NotificationRequest("message-001", null, "customer-001", NotificationType.ORDER_CONFIRMED))
				.isInstanceOf(NullPointerException.class).hasMessage("orderId is required");
		assertThatThrownBy(() -> new NotificationRequest("message-001", "order-001", null, NotificationType.ORDER_CONFIRMED))
				.isInstanceOf(NullPointerException.class).hasMessage("customerId is required");
		assertThatThrownBy(() -> new NotificationRequest("message-001", "order-001", "customer-001", null))
				.isInstanceOf(NullPointerException.class).hasMessage("notificationType is required");
	}
}
