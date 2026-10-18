package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationRequest;
import io.github._hey.order_processing_platform.inventory.application.InventoryReservationResult;
import io.github._hey.order_processing_platform.inventory.application.InventoryReservationSimulator;

@Component
public class InventoryReservationRequiredListener {

	private static final Logger LOGGER = LoggerFactory.getLogger(InventoryReservationRequiredListener.class);

	private final InventoryReservationRequiredPayloadConverter payloadConverter;
	private final InventoryReservationSimulator simulator;
	private final RabbitMqInventoryReservationResultPublisher resultPublisher;

	public InventoryReservationRequiredListener(
			InventoryReservationRequiredPayloadConverter payloadConverter,
			InventoryReservationSimulator simulator,
			RabbitMqInventoryReservationResultPublisher resultPublisher
	) {
		this.payloadConverter = Objects.requireNonNull(payloadConverter, "payloadConverter is required");
		this.simulator = Objects.requireNonNull(simulator, "simulator is required");
		this.resultPublisher = Objects.requireNonNull(resultPublisher, "resultPublisher is required");
	}

	@RabbitListener(
			queues = "${inventory.simulator.rabbitmq.inventory-reservation-required.queue:inventory.inventory-reservation-required.queue}",
			autoStartup = "${inventory.simulator.rabbitmq.inventory-reservation-required.listener.enabled:true}"
	)
	public void onMessage(Message message) {
		InventoryReservationRequest request;
		try {
			request = payloadConverter.convert(message);
		} catch (InventoryReservationRequiredPayloadConversionException exception) {
			LOGGER.warn("Discarding invalid inventory reservation required message: {}", exception.getMessage());
			return;
		}
		InventoryReservationResult result = simulator.reserve(request);
		resultPublisher.publish(result);
	}
}
