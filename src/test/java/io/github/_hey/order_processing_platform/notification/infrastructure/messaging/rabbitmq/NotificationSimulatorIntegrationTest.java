package io.github._hey.order_processing_platform.notification.infrastructure.messaging.rabbitmq;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.notification.application.NotificationSimulator;
import io.github._hey.order_processing_platform.notification.application.NotificationType;

@SpringBootTest(properties = {
		"notification.simulator.rabbitmq.order-events.listener.enabled=true",
		"notification.simulator.rabbitmq.order-events.queue=notification.order-events.integration.queue"
})
@Testcontainers
class NotificationSimulatorIntegrationTest {

	private static final String QUEUE_NAME = "notification.order-events.integration.queue";

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Container
	private static final RabbitMQContainer RABBITMQ = new RabbitMQContainer(
			DockerImageName.parse("rabbitmq:3.13-management-alpine")
	);

	@Autowired
	private RabbitAdmin rabbitAdmin;

	@Autowired
	private RabbitTemplate rabbitTemplate;

	@Autowired
	@Qualifier("notificationSimulatorSpy")
	private NotificationSimulator notificationSimulator;

	@DynamicPropertySource
	static void registerProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
		registry.add("spring.rabbitmq.host", RABBITMQ::getHost);
		registry.add("spring.rabbitmq.port", RABBITMQ::getAmqpPort);
		registry.add("spring.rabbitmq.username", RABBITMQ::getAdminUsername);
		registry.add("spring.rabbitmq.password", RABBITMQ::getAdminPassword);
	}

	@BeforeEach
	void setUp() {
		rabbitAdmin.purgeQueue(QUEUE_NAME, true);
		reset(notificationSimulator);
	}

	@Test
	void deliversOrderConfirmedToNotificationSimulator() {
		send("message-confirmed", NotificationOrderEventsConsumerTopology.ORDER_CONFIRMED_ROUTING_KEY, """
				{"messageId":"message-confirmed","orderId":"order-001","customerId":"customer-001","confirmedAt":"2026-01-01T00:00:00Z","occurredAt":"2026-01-01T00:00:00Z"}\
				""");

		verify(notificationSimulator, timeout(5000)).notify(argThat(request ->
				request.messageId().equals("message-confirmed")
						&& request.notificationType() == NotificationType.ORDER_CONFIRMED
		));
	}

	@Test
	void deliversOrderCancelledToNotificationSimulator() {
		send("message-cancelled", NotificationOrderEventsConsumerTopology.ORDER_CANCELLED_ROUTING_KEY, """
				{"messageId":"message-cancelled","orderId":"order-001","customerId":"customer-001","orderLines":[{"productId":"product-001","quantity":1}],"cancellationReason":"PAYMENT_FAILED","cancelledAt":"2026-01-01T00:00:00Z","occurredAt":"2026-01-01T00:00:00Z"}\
				""");

		verify(notificationSimulator, timeout(5000)).notify(argThat(request ->
				request.messageId().equals("message-cancelled")
						&& request.notificationType() == NotificationType.ORDER_CANCELLED
		));
	}

	private void send(String messageId, String routingKey, String payload) {
		Message message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
				.setContentType(MessageProperties.CONTENT_TYPE_JSON)
				.setContentEncoding(StandardCharsets.UTF_8.name())
				.setMessageId(messageId)
				.build();
		rabbitTemplate.send(NotificationOrderEventsConsumerTopology.EXCHANGE, routingKey, message);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Configuration {

		@Bean
		@Primary
		NotificationSimulator notificationSimulatorSpy() {
			return spy(new NotificationSimulator());
		}

		@Bean
		RabbitAdmin rabbitAdmin(
				ConnectionFactory connectionFactory,
				@Qualifier("orderingEventsExchange") TopicExchange orderingExchange,
				@Qualifier("notificationOrderEventsQueue") Queue queue,
				@Qualifier("notificationOrderConfirmedBinding") Binding confirmedBinding,
				@Qualifier("notificationOrderCancelledBinding") Binding cancelledBinding
		) {
			RabbitAdmin rabbitAdmin = new RabbitAdmin(connectionFactory);
			rabbitAdmin.setExplicitDeclarationsOnly(true);
			orderingExchange.setAdminsThatShouldDeclare(rabbitAdmin);
			queue.setAdminsThatShouldDeclare(rabbitAdmin);
			confirmedBinding.setAdminsThatShouldDeclare(rabbitAdmin);
			cancelledBinding.setAdminsThatShouldDeclare(rabbitAdmin);
			return rabbitAdmin;
		}
	}
}
