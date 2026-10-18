package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class InventoryRabbitMqTopologyConfiguration {

	@Bean
	TopicExchange inventoryEventsExchange() {
		return new TopicExchange(InventoryPublishedTopology.EXCHANGE, true, false);
	}

	@Bean
	Queue inventoryReservationRequiredQueue(
			@Value("${inventory.simulator.rabbitmq.inventory-reservation-required.queue:inventory.inventory-reservation-required.queue}")
			String queueName
	) {
		return new Queue(queueName, true, false, false);
	}

	@Bean
	Binding inventoryReservationRequiredBinding(
			@Qualifier("inventoryReservationRequiredQueue") Queue queue
	) {
		return new Binding(
				queue.getName(),
				Binding.DestinationType.QUEUE,
				InventoryReservationRequiredConsumerTopology.EXCHANGE,
				InventoryReservationRequiredConsumerTopology.ROUTING_KEY,
				null
		);
	}
}
