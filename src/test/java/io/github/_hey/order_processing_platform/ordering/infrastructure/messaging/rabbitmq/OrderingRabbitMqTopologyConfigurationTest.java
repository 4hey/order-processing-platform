package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

import io.github._hey.order_processing_platform.ordering.application.outbox.OrderingPublishedTopology;

class OrderingRabbitMqTopologyConfigurationTest {

	private final OrderingRabbitMqTopologyConfiguration configuration =
			new OrderingRabbitMqTopologyConfiguration();

	@Test
	void declaresOrderingPublishedExchangeAsDurableTopicExchange() {
		TopicExchange exchange = configuration.orderingEventsExchange();

		assertThat(exchange.getName()).isEqualTo(OrderingPublishedTopology.EXCHANGE);
		assertThat(exchange.isDurable()).isTrue();
		assertThat(exchange.isAutoDelete()).isFalse();
	}

	@Test
	void declaresInventoryResultQueueAndBindings() {
		Queue queue = configuration.inventoryReservationResultQueue("inventory-result.queue");

		assertDurableQueue(queue, "inventory-result.queue");
		assertBinding(
				configuration.inventoryReservationSucceededBinding(queue),
				queue,
				InventoryReservationResultConsumerTopology.EXCHANGE,
				InventoryReservationResultConsumerTopology.SUCCEEDED_ROUTING_KEY
		);
		assertBinding(
				configuration.inventoryReservationFailedBinding(queue),
				queue,
				InventoryReservationResultConsumerTopology.EXCHANGE,
				InventoryReservationResultConsumerTopology.FAILED_ROUTING_KEY
		);
	}

	@Test
	void declaresPaymentResultQueueAndBindings() {
		Queue queue = configuration.paymentConfirmationResultQueue("payment-result.queue");

		assertDurableQueue(queue, "payment-result.queue");
		assertBinding(
				configuration.paymentConfirmationSucceededBinding(queue),
				queue,
				PaymentConfirmationResultConsumerTopology.EXCHANGE,
				PaymentConfirmationResultConsumerTopology.SUCCEEDED_ROUTING_KEY
		);
		assertBinding(
				configuration.paymentConfirmationFailedBinding(queue),
				queue,
				PaymentConfirmationResultConsumerTopology.EXCHANGE,
				PaymentConfirmationResultConsumerTopology.FAILED_ROUTING_KEY
		);
	}

	private static void assertDurableQueue(Queue queue, String name) {
		assertThat(queue.getName()).isEqualTo(name);
		assertThat(queue.isDurable()).isTrue();
		assertThat(queue.isExclusive()).isFalse();
		assertThat(queue.isAutoDelete()).isFalse();
	}

	private static void assertBinding(Binding binding, Queue queue, String exchange, String routingKey) {
		assertThat(binding.getDestination()).isEqualTo(queue.getName());
		assertThat(binding.getDestinationType()).isEqualTo(Binding.DestinationType.QUEUE);
		assertThat(binding.getExchange()).isEqualTo(exchange);
		assertThat(binding.getRoutingKey()).isEqualTo(routingKey);
	}
}
