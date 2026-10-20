package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.notification.application.NotificationRequest;
import io.github._hey.order_processing_platform.notification.application.NotificationSimulator;

@Component
public class NotificationOrderEventsListener {

	private static final Logger LOGGER = LoggerFactory.getLogger(NotificationOrderEventsListener.class);

	private final NotificationPayloadConverter payloadConverter;
	private final NotificationSimulator simulator;

	public NotificationOrderEventsListener(
			NotificationPayloadConverter payloadConverter,
			NotificationSimulator simulator
	) {
		this.payloadConverter = Objects.requireNonNull(payloadConverter, "payloadConverter is required");
		this.simulator = Objects.requireNonNull(simulator, "simulator is required");
	}

	@RabbitListener(
			queues = "${notification.simulator.rabbitmq.order-events.queue:notification.order-events.queue}",
			autoStartup = "${notification.simulator.rabbitmq.order-events.listener.enabled:true}"
	)
	public void onMessage(Message message) {
		NotificationRequest request;
		try {
			request = payloadConverter.convert(message);
		} catch (NotificationPayloadConversionException exception) {
			LOGGER.warn("Discarding invalid notification message: {}", exception.getMessage());
			return;
		}
		simulator.notify(request);
	}
}
