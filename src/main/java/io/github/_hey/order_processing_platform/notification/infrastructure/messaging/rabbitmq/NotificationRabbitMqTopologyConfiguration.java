package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class NotificationRabbitMqTopologyConfiguration {

	@Bean
	Queue notificationOrderEventsQueue(
			@Value("${notification.simulator.rabbitmq.order-events.queue:notification.order-events.queue}")
			String queueName
	) {
		return new Queue(queueName, true, false, false);
	}

	@Bean
	Binding notificationOrderConfirmedBinding(
			@Qualifier("notificationOrderEventsQueue") Queue queue
	) {
		return binding(queue, NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY);
	}

	@Bean
	Binding notificationOrderCancelledBinding(
			@Qualifier("notificationOrderEventsQueue") Queue queue
	) {
		return binding(queue, NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY);
	}

	private static Binding binding(Queue queue, String routingKey) {
		return new Binding(queue.getName(), Binding.DestinationType.QUEUE,
				NotificationOrderEventsConsumerTopology.EXCHANGE, routingKey, null);
	}
}
