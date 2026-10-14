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

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageProcessingStartProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.application.outbox.StaleOutboxMessageRecoveryProcessor;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import jakarta.persistence.EntityManager;

@SpringBootTest(properties = "ordering.outbox-publisher.processing-timeout=PT4M")
@Testcontainers
class OutboxMessageProcessorTransactionIntegrationTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Instant NOW = Instant.parse("2026-07-27T10:07:00Z");
	private static final String PROCESSING_TOKEN = "processing-token-001";
	private static final String PAYLOAD = "{\"messageId\":\"message-001\",\"orderId\":\"order-001\",\"orderLines\":[],\"occurredAt\":\"2026-07-27T10:00:00Z\"}";

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private OutboxMessageProcessingStartProcessor processingStartProcessor;

	@Autowired
	private StaleOutboxMessageRecoveryProcessor recoveryProcessor;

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
		jdbcTemplate.update("DELETE FROM outbox_messages");
	}

	@Test
	void rollsBackProcessingStartWhenSaveFails() {
		insertOutboxMessage("message-001", OutboxMessageStatus.PENDING, null);

		assertThatThrownBy(() -> processingStartProcessor.start())
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outbox save failed");

		assertThat(status("message-001")).isEqualTo(OutboxMessageStatus.PENDING.name());
		assertThat(processingStartedAt("message-001")).isNull();
		assertThat(processingToken("message-001")).isNull();
	}

	@Test
	void rollsBackStaleRecoveryWhenSaveFails() {
		insertOutboxMessage("message-001", OutboxMessageStatus.PROCESSING, PROCESSING_STARTED_AT);

		assertThatThrownBy(() -> recoveryProcessor.recover())
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outbox save failed");

		assertThat(status("message-001")).isEqualTo(OutboxMessageStatus.PROCESSING.name());
		assertThat(processingStartedAt("message-001")).isEqualTo(PROCESSING_STARTED_AT);
		assertThat(processingToken("message-001")).isEqualTo(PROCESSING_TOKEN);
	}

	private String status(String id) {
		return jdbcTemplate.queryForObject(
				"SELECT status FROM outbox_messages WHERE id = ?",
				String.class,
				id
		);
	}

	private Instant processingStartedAt(String id) {
		return jdbcTemplate.queryForObject(
				"SELECT processing_started_at FROM outbox_messages WHERE id = ?",
				Instant.class,
				id
		);
	}

	private String processingToken(String id) {
		return jdbcTemplate.queryForObject(
				"SELECT processing_token FROM outbox_messages WHERE id = ?",
				String.class,
				id
		);
	}

	private void insertOutboxMessage(String id, OutboxMessageStatus status, Instant processingStartedAt) {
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
				id,
				"InventoryReservationRequired",
				"Order",
				"order-001",
				PAYLOAD,
				"ordering.events",
				"inventory.reservation.required",
				status.name(),
				Timestamp.from(OCCURRED_AT),
				processingStartedAt == null ? null : Timestamp.from(processingStartedAt),
				status == OutboxMessageStatus.PROCESSING ? PROCESSING_TOKEN : null,
				null,
				Timestamp.from(CREATED_AT),
				0,
				null
		);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FailingOutboxMessageRepositoryConfiguration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

		@Bean
		@Primary
		OutboxMessageRepository failingOutboxMessageRepository(
				JpaOutboxMessageRepository delegate,
				EntityManager entityManager
		) {
			return new FailingSaveAllOutboxMessageRepository(delegate, entityManager);
		}
	}

	private static class FailingSaveAllOutboxMessageRepository implements OutboxMessageRepository {

		private final JpaOutboxMessageRepository delegate;
		private final EntityManager entityManager;

		private FailingSaveAllOutboxMessageRepository(
				JpaOutboxMessageRepository delegate,
				EntityManager entityManager
		) {
			this.delegate = delegate;
			this.entityManager = entityManager;
		}

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			delegate.saveAll(messages);
			entityManager.flush();
			throw new ApplicationException("outbox save failed");
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			return delegate.findPendingMessages(limit);
		}

		@Override
		public List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit) {
			return delegate.findStaleProcessingMessages(threshold, limit);
		}

		@Override
		public void save(OutboxMessage message) {
			delegate.save(message);
		}

		@Override
		public boolean saveIfProcessingTokenMatches(OutboxMessage message, String expectedProcessingToken) {
			return delegate.saveIfProcessingTokenMatches(message, expectedProcessingToken);
		}
	}
}
