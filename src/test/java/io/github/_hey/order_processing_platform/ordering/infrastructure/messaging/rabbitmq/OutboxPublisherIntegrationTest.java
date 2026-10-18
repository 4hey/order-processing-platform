package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxPublisher;
import io.github._hey.order_processing_platform.ordering.application.outbox.OrderingPublishedTopology;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"ordering.outbox-publisher.recovery-batch-size=10",
		"ordering.outbox-publisher.processing-start-batch-size=10",
		"ordering.outbox-publisher.max-publish-failure-count=3"
})
@Testcontainers
class OutboxPublisherIntegrationTest {

	private static final String QUEUE_NAME = "inventory.reservation.required.queue";
	private static final String ROUTING_KEY = "inventory.reservation.required";
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PUBLISHED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final String PAYLOAD = """
			{"messageId":"outbox-message-001","orderId":"order-001","orderLines":[{"productId":"product-001","quantity":2}],"occurredAt":"2026-07-27T10:00:00Z"}\
			""";

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Container
	private static final RabbitMQContainer RABBITMQ = new RabbitMQContainer(
			DockerImageName.parse("rabbitmq:3.13-management-alpine")
	);

	@Autowired
	private OutboxPublisher outboxPublisher;

	@Autowired
	private JdbcTemplate jdbcTemplate;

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
		jdbcTemplate.update("DELETE FROM outbox_messages");
		rabbitAdmin.purgeQueue(QUEUE_NAME, true);
	}

	@Test
	void publishesPendingOutboxMessageToRabbitMqAndMarksItPublished() throws Exception {
		insertPendingOutboxMessage();

		outboxPublisher.publishPendingMessages();

		Message message = rabbitTemplate.receive(QUEUE_NAME, 5000);
		assertThat(message).isNotNull();
		assertThat(objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8)))
				.isEqualTo(objectMapper.readTree(PAYLOAD));
		assertThat(message.getMessageProperties().getMessageId()).isEqualTo("outbox-message-001");
		assertThat(message.getMessageProperties().getType()).isEqualTo("InventoryReservationRequired");
		assertThat(message.getMessageProperties().getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM outbox_messages WHERE id = ?",
				String.class,
				"outbox-message-001"
		)).isEqualTo(OutboxMessageStatus.PUBLISHED.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT published_at FROM outbox_messages WHERE id = ?",
				Instant.class,
				"outbox-message-001"
		)).isEqualTo(PUBLISHED_AT);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT processing_started_at FROM outbox_messages WHERE id = ?",
				Instant.class,
				"outbox-message-001"
		)).isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT processing_token FROM outbox_messages WHERE id = ?",
				String.class,
				"outbox-message-001"
		)).isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT publish_failure_count FROM outbox_messages WHERE id = ?",
				Integer.class,
				"outbox-message-001"
		)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT last_error FROM outbox_messages WHERE id = ?",
				String.class,
				"outbox-message-001"
		)).isNull();
	}

	private void insertPendingOutboxMessage() {
		jdbcTemplate.update(
				"""
						INSERT INTO outbox_messages (
						    id,
						    event_type,
						    aggregate_type,
						    aggregate_id,
						    payload,
						    exchange,
						    routing_key,
						    status,
						    occurred_at,
						    processing_started_at,
						    processing_token,
						    published_at,
						    created_at,
						    publish_failure_count,
						    last_error
						)
						VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				"outbox-message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				PAYLOAD,
				OrderingPublishedTopology.EXCHANGE,
				ROUTING_KEY,
				OutboxMessageStatus.PENDING.name(),
				Timestamp.from(OCCURRED_AT),
				null,
				null,
				null,
				Timestamp.from(CREATED_AT),
				0,
				null
		);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class OutboxPublisherIntegrationTestConfiguration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(PUBLISHED_AT, ZoneOffset.UTC);
		}

		@Bean
		RabbitAdmin rabbitAdmin(
				ConnectionFactory connectionFactory,
				@Qualifier("orderingEventsExchange") TopicExchange exchange,
				@Qualifier("outboxPublisherInventoryReservationRequiredTestQueue") Queue queue,
				@Qualifier("outboxPublisherInventoryReservationRequiredTestBinding") Binding binding
		) {
			RabbitAdmin rabbitAdmin = new RabbitAdmin(connectionFactory);
			rabbitAdmin.setExplicitDeclarationsOnly(true);
			exchange.setAdminsThatShouldDeclare(rabbitAdmin);
			queue.setAdminsThatShouldDeclare(rabbitAdmin);
			binding.setAdminsThatShouldDeclare(rabbitAdmin);
			return rabbitAdmin;
		}

		@Bean
		Queue outboxPublisherInventoryReservationRequiredTestQueue() {
			return new Queue(QUEUE_NAME, false, false, true);
		}

		@Bean
		Binding outboxPublisherInventoryReservationRequiredTestBinding(
				@Qualifier("outboxPublisherInventoryReservationRequiredTestQueue") Queue queue
		) {
			return new Binding(
					queue.getName(),
					Binding.DestinationType.QUEUE,
					OrderingPublishedTopology.EXCHANGE,
					ROUTING_KEY,
					null
			);
		}
	}
}
