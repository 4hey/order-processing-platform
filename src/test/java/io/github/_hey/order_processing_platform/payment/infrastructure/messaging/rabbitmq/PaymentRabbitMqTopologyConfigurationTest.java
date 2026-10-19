package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class PaymentRabbitMqTopologyConfigurationTest {

	@Test
	void declaresOwnedExchangeQueueAndBindingWithoutDeclaringOrderingExchange() {
		try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
				PaymentRabbitMqTopologyConfiguration.class
		)) {
			Map<String, TopicExchange> exchanges = context.getBeansOfType(TopicExchange.class);
			assertThat(exchanges).containsOnlyKeys("paymentEventsExchange");
			TopicExchange exchange = exchanges.get("paymentEventsExchange");
			assertThat(exchange.getName()).isEqualTo(PaymentPublishedTopology.EXCHANGE);
			assertThat(exchange.isDurable()).isTrue();
			assertThat(exchange.isAutoDelete()).isFalse();

			Queue queue = context.getBean("paymentConfirmationRequiredQueue", Queue.class);
			assertThat(queue.getName()).isEqualTo("payment.payment-confirmation-required.queue");
			assertThat(queue.isDurable()).isTrue();
			assertThat(queue.isExclusive()).isFalse();
			assertThat(queue.isAutoDelete()).isFalse();

			Binding binding = context.getBean("paymentConfirmationRequiredBinding", Binding.class);
			assertThat(binding.getDestination()).isEqualTo(queue.getName());
			assertThat(binding.getExchange()).isEqualTo(PaymentConfirmationRequiredConsumerTopology.EXCHANGE);
			assertThat(binding.getRoutingKey()).isEqualTo(PaymentConfirmationRequiredConsumerTopology.ROUTING_KEY);
		}
	}
}
