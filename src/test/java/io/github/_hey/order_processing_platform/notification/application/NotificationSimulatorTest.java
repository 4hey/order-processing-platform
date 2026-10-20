package io.github._hey.order_processing_platform.notification.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class NotificationSimulatorTest {

	@Test
	void processesOrderConfirmedNotification() {
		assertThatCode(() -> new NotificationSimulator().notify(request(NotificationType.ORDER_CONFIRMED)))
				.doesNotThrowAnyException();
	}

	@Test
	void processesOrderCancelledNotification() {
		assertThatCode(() -> new NotificationSimulator().notify(request(NotificationType.ORDER_CANCELLED)))
				.doesNotThrowAnyException();
	}

	@Test
	void rejectsNullRequest() {
		assertThatThrownBy(() -> new NotificationSimulator().notify(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("request is required");
	}

	private static NotificationRequest request(NotificationType notificationType) {
		return new NotificationRequest("message-001", "order-001", "customer-001", notificationType);
	}
}
