package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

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

import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessagePublishProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

@SpringBootTest(properties = {
		"ordering.outbox-publisher.scheduling.enabled=false",
		"ordering.outbox-publisher.max-publish-failure-count=3"
})
@Testcontainers
class OutboxPublishFailureInspectionViewRollbackIntegrationTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:01:30Z");
	private static final Instant DETECTED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final String PROCESSING_TOKEN = "processing-token-001";

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private OutboxMessageRepository outboxMessageRepository;

	@Autowired
	private OutboxMessagePublishProcessor processor;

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
		jdbcTemplate.update("DELETE FROM order_inspection_views");
		jdbcTemplate.update("DELETE FROM outbox_messages");
	}

	@Test
	void rollsBackOutboxMessageFailedUpdateWhenInspectionViewSaveFails() {
		OutboxMessage message = processingOutboxMessage();
		outboxMessageRepository.save(message);

		assertThatThrownBy(() -> processor.publishOne(message))
				.isInstanceOf(RuntimeException.class)
				.hasMessage("inspection save failed");

		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM outbox_messages
						WHERE id = ?
						  AND status = ?
						  AND processing_started_at = ?
						  AND processing_token = ?
						  AND publish_failure_count = ?
						  AND last_error = ?
						""",
				Integer.class,
				"outbox-message-001",
				OutboxMessageStatus.PROCESSING.name(),
				Timestamp.from(PROCESSING_STARTED_AT),
				PROCESSING_TOKEN,
				2,
				"previous error"
		)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM order_inspection_views",
				Integer.class
		)).isZero();
	}

	private static OutboxMessage processingOutboxMessage() {
		return OutboxMessage.reconstruct(
				"outbox-message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.PROCESSING,
				OCCURRED_AT,
				PROCESSING_STARTED_AT,
				PROCESSING_TOKEN,
				null,
				CREATED_AT,
				2,
				"previous error"
		);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class OutboxPublishFailureInspectionViewRollbackIntegrationTestConfiguration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(DETECTED_AT, ZoneOffset.UTC);
		}

		@Bean
		@Primary
		OutboxMessagePublisher failingOutboxMessagePublisher() {
			return message -> {
				throw new RuntimeException("rabbitmq unavailable");
			};
		}

		@Bean
		@Primary
		OrderInspectionRepository failingOrderInspectionRepository() {
			return new FailingOrderInspectionRepository();
		}
	}

	private static class FailingOrderInspectionRepository implements OrderInspectionRepository {

		@Override
		public void save(OrderInspectionView inspectionView) {
			throw new RuntimeException("inspection save failed");
		}

		@Override
		public boolean existsUnresolvedIssue(OrderInspectionView inspectionView) {
			return false;
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return List.of();
		}
	}
}
