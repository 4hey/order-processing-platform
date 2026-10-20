package io.github._hey.order_processing_platform.notification.application;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class NotificationSimulator {

	private static final Logger LOGGER = LoggerFactory.getLogger(NotificationSimulator.class);

	public void notify(NotificationRequest request) {
		Objects.requireNonNull(request, "request is required");
		switch (request.notificationType()) {
			case ORDER_CONFIRMED ->
					LOGGER.info(
							"Simulated order confirmed notification: messageId={}, orderId={}, customerId={}",
							request.messageId(),
							request.orderId(),
							request.customerId()
					);
			case ORDER_CANCELLED ->
					LOGGER.info(
							"Simulated order cancelled notification: messageId={}, orderId={}, customerId={}",
							request.messageId(),
							request.orderId(),
							request.customerId()
					);
		}
	}
}
