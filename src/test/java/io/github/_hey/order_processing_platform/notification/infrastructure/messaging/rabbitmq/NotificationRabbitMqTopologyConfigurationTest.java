package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class NotificationRabbitMqTopologyConfigurationTest {

	@Test
	void declaresOwnedQueueAndBindingsWithoutDeclaringOrderingExchange() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
				NotificationRabbitMqTopologyConfiguration.class
		)) {
			assertThat(context.getBeansOfType(TopicExchange.class)).isEmpty();
			Queue queue = context.getBean("notificationOrderEventsQueue", Queue.class);
			assertThat(queue.getName()).isEqualTo("notification.order-events.queue");
			assertThat(queue.isDurable()).isTrue();
			assertThat(queue.isExclusive()).isFalse();
			assertThat(queue.isAutoDelete()).isFalse();

			Map<String, Binding> bindings = context.getBeansOfType(Binding.class);
			assertBinding(bindings.get("notificationOrderConfirmedBinding"), queue,
					NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY);
			assertBinding(bindings.get("notificationOrderCancelledBinding"), queue,
					NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY);
		}
	}

	private static void assertBinding(Binding binding, Queue queue, String routingKey) {
		assertThat(binding.getDestination()).isEqualTo(queue.getName());
		assertThat(binding.getExchange()).isEqualTo(NotificationOrderEventsConsumerTopology.EXCHANGE);
		assertThat(binding.getRoutingKey()).isEqualTo(routingKey);
	}
}
