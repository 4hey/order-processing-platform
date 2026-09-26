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
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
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

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;

@SpringBootTest(properties = {
		"ordering.rabbitmq.inventory-reservation-result.listener.enabled=true",
		"ordering.rabbitmq.inventory-reservation-result.queue=inventory.reservation.results.integration.queue"
})
@Testcontainers
class InventoryReservationResultListenerIntegrationTest {

	private static final String QUEUE_NAME = "inventory.reservation.results.integration.queue";
	private static final String EXCHANGE_NAME = "inventory.reservation.results.integration.exchange";
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant RESULT_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant DETECTED_AT = Instant.parse("2026-07-27T10:02:00Z");

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Container
	private static final RabbitMQContainer RABBITMQ = new RabbitMQContainer(
			DockerImageName.parse("rabbitmq:3.13-management-alpine")
	);

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private RabbitAdmin rabbitAdmin;

	@Autowired
	private RabbitTemplate rabbitTemplate;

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
		jdbcTemplate.update("DELETE FROM processed_messages");
		jdbcTemplate.update("DELETE FROM order_inspection_views");
		jdbcTemplate.update("DELETE FROM outbox_messages");
		jdbcTemplate.update("DELETE FROM order_lines");
		jdbcTemplate.update("DELETE FROM orders");
		rabbitAdmin.purgeQueue(QUEUE_NAME, true);
	}

	@Test
	void receivesInventoryReservationSucceededAndStoresOrderUpdateOutboxAndProcessedMessage() {
		insertAwaitingInventoryOrder("order-001");

		sendInventoryResult(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"inventory-result-001","orderId":"order-001","occurredAt":"2026-07-27T10:01:00Z"}\
						"""
		);

		waitUntil(() -> count("processed_messages") == 1);

		assertThat(orderStatus("order-001")).isEqualTo("AWAITING_PAYMENT_CONFIRMATION");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status_changed_at FROM orders WHERE order_id = ?",
				Instant.class,
				"order-001"
		)).isEqualTo(RESULT_AT);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT event_type FROM outbox_messages WHERE aggregate_id = ?",
				String.class,
				"order-001"
		)).isEqualTo("PaymentConfirmationRequired");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM outbox_messages WHERE aggregate_id = ?",
				String.class,
				"order-001"
		)).isEqualTo(OutboxMessageStatus.PENDING.name());
		assertThat(count("order_inspection_views")).isZero();
	}

	@Test
	void receivesInventoryReservationFailedAndStoresOrderUpdateOutboxAndProcessedMessage() {
		insertAwaitingInventoryOrder("order-002");

		sendInventoryResult(
				InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY,
				"""
						{"messageId":"inventory-result-002","orderId":"order-002","failureReason":"SHORTAGE","occurredAt":"2026-07-27T10:01:00Z"}\
						"""
		);

		waitUntil(() -> count("processed_messages") == 1);

		assertThat(orderStatus("order-002")).isEqualTo("CANCELLED");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT cancellation_reason FROM orders WHERE order_id = ?",
				String.class,
				"order-002"
		)).isEqualTo("INVENTORY_SHORTAGE");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status_changed_at FROM orders WHERE order_id = ?",
				Instant.class,
				"order-002"
		)).isEqualTo(RESULT_AT);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT event_type FROM outbox_messages WHERE aggregate_id = ?",
				String.class,
				"order-002"
		)).isEqualTo("OrderCancelled");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM outbox_messages WHERE aggregate_id = ?",
				String.class,
				"order-002"
		)).isEqualTo(OutboxMessageStatus.PENDING.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT message_type FROM processed_messages WHERE message_id = ?",
				String.class,
				"inventory-result-002"
		)).isEqualTo("InventoryReservationFailed");
		assertThat(count("order_inspection_views")).isZero();
	}

	@Test
	void recordsConflictingMessageWhenOrderStateDoesNotAcceptInventoryResult() {
		insertCancelledOrder("order-002");

		sendInventoryResult(
				InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY,
				"""
						{"messageId":"inventory-result-002","orderId":"order-002","occurredAt":"2026-07-27T10:01:00Z"}\
						"""
		);

		waitUntil(() -> count("processed_messages") == 1);

		assertThat(orderStatus("order-002")).isEqualTo("CANCELLED");
		assertThat(count("outbox_messages")).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT issue_type FROM order_inspection_views WHERE message_id = ?",
				String.class,
				"inventory-result-002"
		)).isEqualTo(IssueType.CONFLICTING_MESSAGE.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT order_status FROM order_inspection_views WHERE message_id = ?",
				String.class,
				"inventory-result-002"
		)).isEqualTo("CANCELLED");
	}

	@Test
	void recordsInvalidMessageWhenPayloadHasMessageIdButCannotBeProcessed() {
		sendInventoryResult(
				InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY,
				"""
						{"messageId":"inventory-result-003","occurredAt":"2026-07-27T10:01:00Z"}\
						"""
		);

		waitUntil(() -> count("processed_messages") == 1);

		assertThat(count("orders")).isZero();
		assertThat(count("outbox_messages")).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT issue_type FROM order_inspection_views WHERE message_id = ?",
				String.class,
				"inventory-result-003"
		)).isEqualTo(IssueType.INVALID_MESSAGE.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT aggregate_id FROM processed_messages WHERE message_id = ?",
				String.class,
				"inventory-result-003"
		)).isNull();
	}

	@Test
	void recordsInvalidMessageWhenFailedPayloadDoesNotHaveFailureReason() {
		sendInventoryResult(
				InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY,
				"""
						{"messageId":"inventory-result-004","orderId":"order-004","occurredAt":"2026-07-27T10:01:00Z"}\
						"""
		);
		sendInventoryResult(
				InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY,
				"""
						{"messageId":"inventory-result-005","orderId":"order-005","failureReason":" ","occurredAt":"2026-07-27T10:01:00Z"}\
						"""
		);

		waitUntil(() -> count("processed_messages") == 2);

		assertThat(count("orders")).isZero();
		assertThat(count("outbox_messages")).isZero();
		assertThat(issueType("inventory-result-004")).isEqualTo(IssueType.INVALID_MESSAGE.name());
		assertThat(issueReason("inventory-result-004")).isEqualTo("failureReason is required");
		assertThat(issueType("inventory-result-005")).isEqualTo(IssueType.INVALID_MESSAGE.name());
		assertThat(issueReason("inventory-result-005")).isEqualTo("failureReason is required");
	}

	private void sendInventoryResult(String routingKey, String payload) {
		Message message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
				.setContentType(MessageProperties.CONTENT_TYPE_JSON)
				.setContentEncoding(StandardCharsets.UTF_8.name())
				.setMessageId(routingKey + "-amqp-message")
				.build();
		rabbitTemplate.send(EXCHANGE_NAME, routingKey, message);
	}

	private void insertAwaitingInventoryOrder(String orderId) {
		insertOrder(orderId, "AWAITING_INVENTORY_RESERVATION", null, null);
		insertOrderLine(orderId);
	}

	private void insertCancelledOrder(String orderId) {
		insertOrder(orderId, "CANCELLED", "INVENTORY_SHORTAGE", RESULT_AT);
		insertOrderLine(orderId);
	}

	private void insertOrder(String orderId, String status, String cancellationReason, Instant cancelledAt) {
		jdbcTemplate.update(
				"""
						INSERT INTO orders (
						    order_id,
						    customer_id,
						    status,
						    cancellation_reason,
						    created_at,
						    status_changed_at,
						    confirmed_at,
						    cancelled_at,
						    version
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				orderId,
				"customer-001",
				status,
				cancellationReason,
				Timestamp.from(CREATED_AT),
				Timestamp.from(cancelledAt == null ? CREATED_AT : cancelledAt),
				null,
				cancelledAt == null ? null : Timestamp.from(cancelledAt),
				0
		);
	}

	private void insertOrderLine(String orderId) {
		jdbcTemplate.update(
				"""
						INSERT INTO order_lines (order_id, line_no, product_id, quantity)
						VALUES (?, ?, ?, ?)
						""",
				orderId,
				1,
				"product-001",
				2
		);
	}

	private String orderStatus(String orderId) {
		return jdbcTemplate.queryForObject(
				"SELECT status FROM orders WHERE order_id = ?",
				String.class,
				orderId
		);
	}

	private String issueType(String messageId) {
		return jdbcTemplate.queryForObject(
				"SELECT issue_type FROM order_inspection_views WHERE message_id = ?",
				String.class,
				messageId
		);
	}

	private String issueReason(String messageId) {
		return jdbcTemplate.queryForObject(
				"SELECT issue_reason FROM order_inspection_views WHERE message_id = ?",
				String.class,
				messageId
		);
	}

	private int count(String tableName) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + tableName, Integer.class);
	}

	private static void waitUntil(BooleanCondition condition) {
		AssertionError lastError = null;
		for (int attempt = 0; attempt < 50; attempt++) {
			try {
				assertThat(condition.isSatisfied()).isTrue();
				return;
			} catch (AssertionError error) {
				lastError = error;
				sleep();
			}
		}
		throw lastError;
	}

	private static void sleep() {
		try {
			Thread.sleep(100);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrupted while waiting for listener", exception);
		}
	}

	@FunctionalInterface
	private interface BooleanCondition {

		boolean isSatisfied();
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class InventoryReservationResultListenerIntegrationTestConfiguration {

		@Bean
		Queue inventoryReservationResultQueue() {
			return new Queue(QUEUE_NAME, false, false, true);
		}

		@Bean
		TopicExchange inventoryReservationResultExchange() {
			return new TopicExchange(EXCHANGE_NAME, false, true);
		}

		@Bean
		Binding inventoryReservationSucceededBinding(
				Queue inventoryReservationResultQueue,
				TopicExchange inventoryReservationResultExchange
		) {
			return BindingBuilder.bind(inventoryReservationResultQueue)
					.to(inventoryReservationResultExchange)
					.with(InventoryReservationResultPayloadConverter.SUCCEEDED_ROUTING_KEY);
		}

		@Bean
		Binding inventoryReservationFailedBinding(
				Queue inventoryReservationResultQueue,
				TopicExchange inventoryReservationResultExchange
		) {
			return BindingBuilder.bind(inventoryReservationResultQueue)
					.to(inventoryReservationResultExchange)
					.with(InventoryReservationResultPayloadConverter.FAILED_ROUTING_KEY);
		}

		@Bean
		RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
			return new RabbitAdmin(connectionFactory);
		}

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(DETECTED_AT, ZoneOffset.UTC);
		}
	}
}
