package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationSucceeded;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.service.HandleInventoryReservationResultService;

@SpringBootTest(properties = {
		"ordering.outbox-publisher.scheduling.enabled=false",
		"ordering.rabbitmq.inventory-reservation-result.listener.enabled=false"
})
@Testcontainers
class HandleInventoryReservationResultServiceIntegrationTest {

	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant RESULT_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant NOW = Instant.parse("2026-07-27T10:02:00Z");

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private HandleInventoryReservationResultService service;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@BeforeEach
	void deleteRows() {
		jdbcTemplate.update("DELETE FROM processed_messages");
		jdbcTemplate.update("DELETE FROM order_inspection_views");
		jdbcTemplate.update("DELETE FROM outbox_messages");
		jdbcTemplate.update("DELETE FROM order_lines");
		jdbcTemplate.update("DELETE FROM orders");
	}

	@Test
	void skipsDuplicateInventoryReservationResultMessageUsingProcessedMessages() {
		insertAwaitingInventoryOrder("order-duplicate");
		InventoryReservationSucceeded command = new InventoryReservationSucceeded(
				"inventory-result-duplicate",
				"order-duplicate",
				RESULT_AT
		);

		service.handle(command);
		service.handle(command);

		assertThat(orderStatus("order-duplicate")).isEqualTo("AWAITING_PAYMENT_CONFIRMATION");
		assertThat(count("outbox_messages")).isEqualTo(1);
		assertThat(count("processed_messages")).isEqualTo(1);
		assertThat(count("order_inspection_views")).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT processed_at FROM processed_messages WHERE message_id = ?",
				Instant.class,
				"inventory-result-duplicate"
		)).isEqualTo(NOW);
	}

	private void insertAwaitingInventoryOrder(String orderId) {
		jdbcTemplate.update(
				"""
						INSERT INTO orders (
						    order_id,
						    customer_id,
						    payment_method_id,
						    status,
						    cancellation_reason,
						    created_at,
						    status_changed_at,
						    confirmed_at,
						    cancelled_at,
						    version
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				orderId,
				"customer-001",
				"payment-method-001",
				"AWAITING_INVENTORY_RESERVATION",
				null,
				Timestamp.from(CREATED_AT),
				Timestamp.from(CREATED_AT),
				null,
				null,
				0
		);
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

	private int count(String tableName) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + tableName, Integer.class);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class HandleInventoryReservationResultServiceIntegrationTestConfiguration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

		@Bean
		@Primary
		OutboxMessageIdGenerator fixedOutboxMessageIdGenerator() {
			return () -> "outbox-message-001";
		}
	}
}
