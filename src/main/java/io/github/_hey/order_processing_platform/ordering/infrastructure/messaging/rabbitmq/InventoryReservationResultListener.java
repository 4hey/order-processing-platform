package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.handler.InventoryReservationResultHandler;

@Component
public class InventoryReservationResultListener {

	private static final Logger LOGGER = LoggerFactory.getLogger(InventoryReservationResultListener.class);

	private final InventoryReservationResultPayloadConverter payloadConverter;
	private final InventoryReservationResultHandler handler;

	public InventoryReservationResultListener(
			InventoryReservationResultPayloadConverter payloadConverter,
			InventoryReservationResultHandler handler
	) {
		this.payloadConverter = Objects.requireNonNull(payloadConverter, "payloadConverter is required");
		this.handler = Objects.requireNonNull(handler, "handler is required");
	}

	@RabbitListener(
			queues = "${ordering.rabbitmq.inventory-reservation-result.queue:ordering.inventory-reservation-results.queue}",
			autoStartup = "${ordering.rabbitmq.inventory-reservation-result.listener.enabled:true}"
	)
	public void onMessage(Message message) {
		InventoryReservationResultCommand command;
		try {
			command = payloadConverter.convert(message);
		} catch (InventoryReservationResultPayloadConversionException exception) {
			LOGGER.warn("Discarding unrecordable inventory reservation result message: {}", exception.getMessage());
			return;
		}
		handler.handle(command);
	}
}
