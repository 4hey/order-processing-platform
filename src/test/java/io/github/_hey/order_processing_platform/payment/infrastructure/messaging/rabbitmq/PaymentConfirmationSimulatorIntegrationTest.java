package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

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
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"payment.simulator.failed-customer-ids=customer-failed",
		"payment.simulator.rabbitmq.payment-confirmation-required.listener.enabled=true",
		"payment.simulator.rabbitmq.payment-confirmation-required.queue=payment.confirmation-required.integration.queue"
})
@Testcontainers
class PaymentConfirmationSimulatorIntegrationTest {

	private static final String REQUEST_QUEUE_NAME = "payment.confirmation-required.integration.queue";
	private static final String RESULT_QUEUE_NAME = "payment.confirmation-result.integration.queue";
	private static final Instant RESULT_OCCURRED_AT = Instant.parse("2026-07-27T10:01:00Z");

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
	private ObjectMapper objectMapper;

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
		rabbitAdmin.purgeQueue(REQUEST_QUEUE_NAME, true);
		rabbitAdmin.purgeQueue(RESULT_QUEUE_NAME, true);
	}

	@Test
	void publishesSucceededResultWhenCustomerIsNotFailed() throws Exception {
		sendRequest("request-001", "customer-ok");
		Message result = receiveResult();

		assertResult(
				result,
				"request-001",
				PaymentPublishedTopology.SUCCEEDED_ROUTING_KEY,
				"PaymentConfirmationSucceeded"
		);
	}

	@Test
	void publishesFailedResultWhenCustomerIsFailed() throws Exception {
		sendRequest("request-002", "customer-failed");
		Message result = receiveResult();

		assertResult(
				result,
				"request-002",
				PaymentPublishedTopology.FAILED_ROUTING_KEY,
				"PaymentConfirmationFailed"
		);
	}

	private void sendRequest(String requestMessageId, String customerId) {
		String payload = """
				{"messageId":"%s","orderId":"order-001","customerId":"%s","paymentMethodId":"payment-method-001","occurredAt":"2026-07-27T10:00:00Z"}\
				""".formatted(requestMessageId, customerId);
		Message message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
				.setContentType(MessageProperties.CONTENT_TYPE_JSON)
				.setContentEncoding(StandardCharsets.UTF_8.name())
				.setMessageId(requestMessageId)
				.setType("PaymentConfirmationRequired")
				.build();
		rabbitTemplate.send(
				PaymentConfirmationRequiredConsumerTopology.EXCHANGE,
				PaymentConfirmationRequiredConsumerTopology.ROUTING_KEY,
				message
		);
	}

	private Message receiveResult() {
		Message result = rabbitTemplate.receive(RESULT_QUEUE_NAME, 5000);
		assertThat(result).isNotNull();
		return result;
	}

	private void assertResult(
			Message result,
			String requestMessageId,
			String expectedRoutingKey,
			String expectedMessageType
	) throws Exception {
		String expectedResultMessageId = "payment-confirmation-result:" + requestMessageId;
		assertThat(result.getMessageProperties().getReceivedExchange())
				.isEqualTo(PaymentPublishedTopology.EXCHANGE);
		assertThat(result.getMessageProperties().getReceivedRoutingKey()).isEqualTo(expectedRoutingKey);
		assertThat(result.getMessageProperties().getMessageId()).isEqualTo(expectedResultMessageId);
		assertThat(result.getMessageProperties().getType()).isEqualTo(expectedMessageType);
		assertThat(result.getMessageProperties().getContentType())
				.isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
		assertThat(result.getMessageProperties().getContentEncoding())
				.isEqualTo(StandardCharsets.UTF_8.name());
		assertThat(objectMapper.readTree(new String(result.getBody(), StandardCharsets.UTF_8)))
				.isEqualTo(objectMapper.readTree("""
						{"messageId":"%s","orderId":"order-001","occurredAt":"%s"}\
						""".formatted(expectedResultMessageId, RESULT_OCCURRED_AT)));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Configuration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(RESULT_OCCURRED_AT, ZoneOffset.UTC);
		}

		@Bean
		Queue paymentSimulatorResultTestQueue() {
			return new Queue(RESULT_QUEUE_NAME, false, false, false);
		}

		@Bean
		Binding paymentSimulatorSucceededBinding(
				@Qualifier("paymentSimulatorResultTestQueue") Queue queue
		) {
			return resultBinding(queue, PaymentPublishedTopology.SUCCEEDED_ROUTING_KEY);
		}

		@Bean
		Binding paymentSimulatorFailedBinding(
				@Qualifier("paymentSimulatorResultTestQueue") Queue queue
		) {
			return resultBinding(queue, PaymentPublishedTopology.FAILED_ROUTING_KEY);
		}

		@Bean
		RabbitAdmin rabbitAdmin(
				ConnectionFactory connectionFactory,
				@Qualifier("orderingEventsExchange") TopicExchange orderingExchange,
				@Qualifier("paymentEventsExchange") TopicExchange paymentExchange,
				@Qualifier("paymentConfirmationRequiredQueue") Queue requestQueue,
				@Qualifier("paymentConfirmationRequiredBinding") Binding requestBinding,
				@Qualifier("paymentSimulatorResultTestQueue") Queue resultQueue,
				@Qualifier("paymentSimulatorSucceededBinding") Binding succeededBinding,
				@Qualifier("paymentSimulatorFailedBinding") Binding failedBinding
		) {
			RabbitAdmin rabbitAdmin = new RabbitAdmin(connectionFactory);
			rabbitAdmin.setExplicitDeclarationsOnly(true);
			orderingExchange.setAdminsThatShouldDeclare(rabbitAdmin);
			paymentExchange.setAdminsThatShouldDeclare(rabbitAdmin);
			requestQueue.setAdminsThatShouldDeclare(rabbitAdmin);
			requestBinding.setAdminsThatShouldDeclare(rabbitAdmin);
			resultQueue.setAdminsThatShouldDeclare(rabbitAdmin);
			succeededBinding.setAdminsThatShouldDeclare(rabbitAdmin);
			failedBinding.setAdminsThatShouldDeclare(rabbitAdmin);
			return rabbitAdmin;
		}

		private static Binding resultBinding(Queue queue, String routingKey) {
			return new Binding(
					queue.getName(),
					Binding.DestinationType.QUEUE,
					PaymentPublishedTopology.EXCHANGE,
					routingKey,
					null
			);
		}
	}
}
