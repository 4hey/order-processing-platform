package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class InventoryRabbitMqTopologyConfigurationTest {

	@Test
	void declaresOwnedExchangeQueueAndBindingWithoutDeclaringOrderingExchange() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
				InventoryRabbitMqTopologyConfiguration.class
		)) {
			Map<String, TopicExchange> exchanges = context.getBeansOfType(TopicExchange.class);
			assertThat(exchanges).containsOnlyKeys("inventoryEventsExchange");
			TopicExchange exchange = exchanges.get("inventoryEventsExchange");
			assertThat(exchange.getName()).isEqualTo(InventoryPublishedTopology.EXCHANGE);
			assertThat(exchange.isDurable()).isTrue();
			assertThat(exchange.isAutoDelete()).isFalse();

			Queue queue = context.getBean("inventoryReservationRequiredQueue", Queue.class);
			assertThat(queue.getName()).isEqualTo("inventory.inventory-reservation-required.queue");
			assertThat(queue.isDurable()).isTrue();
			assertThat(queue.isExclusive()).isFalse();
			assertThat(queue.isAutoDelete()).isFalse();

			Binding binding = context.getBean("inventoryReservationRequiredBinding", Binding.class);
			assertThat(binding.getDestination()).isEqualTo(queue.getName());
			assertThat(binding.getExchange())
					.isEqualTo(InventoryReservationRequiredConsumerTopology.EXCHANGE);
			assertThat(binding.getRoutingKey())
					.isEqualTo(InventoryReservationRequiredConsumerTopology.ROUTING_KEY);
		}
	}
}
