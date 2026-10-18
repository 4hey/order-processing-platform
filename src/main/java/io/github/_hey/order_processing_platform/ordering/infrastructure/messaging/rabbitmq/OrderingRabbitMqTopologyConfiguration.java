package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github._hey.order_processing_platform.ordering.application.outbox.OrderingPublishedTopology;

@Configuration(proxyBeanMethods = false)
public class OrderingRabbitMqTopologyConfiguration {

	@Bean
	TopicExchange orderingEventsExchange() {
		return new TopicExchange(OrderingPublishedTopology.EXCHANGE, true, false);
	}

	@Bean
	Queue inventoryReservationResultQueue(
			@Value("${ordering.rabbitmq.inventory-reservation-result.queue:ordering.inventory-reservation-results.queue}")
			String queueName
	) {
		return new Queue(queueName, true, false, false);
	}

	@Bean
	Binding inventoryReservationSucceededBinding(
			@Qualifier("inventoryReservationResultQueue") Queue queue
	) {
		return binding(
				queue,
				InventoryReservationResultConsumerTopology.EXCHANGE,
				InventoryReservationResultConsumerTopology.SUCCEEDED_ROUTING_KEY
		);
	}

	@Bean
	Binding inventoryReservationFailedBinding(
			@Qualifier("inventoryReservationResultQueue") Queue queue
	) {
		return binding(
				queue,
				InventoryReservationResultConsumerTopology.EXCHANGE,
				InventoryReservationResultConsumerTopology.FAILED_ROUTING_KEY
		);
	}

	@Bean
	Queue paymentConfirmationResultQueue(
			@Value("${ordering.rabbitmq.payment-confirmation-result.queue:ordering.payment-confirmation-results.queue}")
			String queueName
	) {
		return new Queue(queueName, true, false, false);
	}

	@Bean
	Binding paymentConfirmationSucceededBinding(
			@Qualifier("paymentConfirmationResultQueue") Queue queue
	) {
		return binding(
				queue,
				PaymentConfirmationResultConsumerTopology.EXCHANGE,
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY
		);
	}

	@Bean
	Binding paymentConfirmationFailedBinding(
			@Qualifier("paymentConfirmationResultQueue") Queue queue
	) {
		return binding(
				queue,
				PaymentConfirmationResultConsumerTopology.EXCHANGE,
				PaymentConfirmationResultConsumerTopology.FAILED_ROUTING_KEY
		);
	}

	private static Binding binding(Queue queue, String exchange, String routingKey) {
		return new Binding(
				queue.getName(),
				Binding.DestinationType.QUEUE,
				exchange,
				routingKey,
				null
		);
	}
}
