package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PaymentRabbitMqTopologyConfiguration {

	@Bean
	TopicExchange paymentEventsExchange() {
		return new TopicExchange(PaymentPublishedTopology.EXCHANGE, true, false);
	}

	@Bean
	Queue paymentConfirmationRequiredQueue(
			@Value("${payment.simulator.rabbitmq.payment-confirmation-required.queue:payment.payment-confirmation-required.queue}")
			String queueName
	) {
		return new Queue(queueName, true, false, false);
	}

	@Bean
	Binding paymentConfirmationRequiredBinding(
			@Qualifier("paymentConfirmationRequiredQueue") Queue queue
	) {
		return new Binding(
				queue.getName(),
				Binding.DestinationType.QUEUE,
				PaymentConfirmationRequiredConsumerTopology.EXCHANGE,
				PaymentConfirmationRequiredConsumerTopology.ROUTING_KEY,
				null
		);
	}
}
