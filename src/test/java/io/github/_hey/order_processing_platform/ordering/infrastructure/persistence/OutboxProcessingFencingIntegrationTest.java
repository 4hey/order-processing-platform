package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageProcessingStartProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessagePublishProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.application.outbox.StaleOutboxMessageRecoveryProcessor;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxProcessingTokenGenerator;

@SpringBootTest(properties = {
		"ordering.outbox-publisher.scheduling.enabled=false",
		"ordering.outbox-publisher.processing-start-batch-size=1",
		"ordering.outbox-publisher.recovery-batch-size=1",
		"ordering.outbox-publisher.processing-timeout=PT1S"
})
@Testcontainers
class OutboxProcessingFencingIntegrationTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant STALE_PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Instant PUBLISHED_AT = Instant.parse("2026-07-27T10:03:00Z");
	private static final String PAYLOAD = "{\"messageId\":\"message-001\",\"orderId\":\"order-001\",\"orderLines\":[],\"occurredAt\":\"2026-07-27T10:00:00Z\"}";

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private OutboxMessageRepository outboxMessageRepository;

	@Autowired
	private OrderInspectionRepository orderInspectionRepository;

	@Autowired
	private OutboxMessageProcessingStartProcessor processingStartProcessor;

	@Autowired
	private StaleOutboxMessageRecoveryProcessor recoveryProcessor;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private SequentialOutboxProcessingTokenGenerator processingTokenGenerator;

	@DynamicPropertySource
	static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@BeforeEach
	void deleteRows() {
		processingTokenGenerator.reset();
		jdbcTemplate.update("DELETE FROM order_inspection_views");
		jdbcTemplate.update("DELETE FROM outbox_messages");
	}

	@Test
	void stalePublishedResultDoesNotOverwriteNewProcessingAttempt() {
		insertPendingOutboxMessage();
		OutboxMessage staleAttempt = startProcessingAttempt();
		makeProcessingAttemptStale();
		recoverStaleProcessingAttempt();
		startProcessingAttempt();
		OutboxMessagePublishProcessor processor = publishProcessor(message -> {
		}, 1);

		publishInTransaction(processor, staleAttempt);

		assertCurrentProcessingAttempt("processing-token-002");
		assertThat(inspectionViewCount()).isZero();
	}

	@Test
	void staleFailedResultDoesNotOverwriteNewProcessingAttemptOrCreateInspectionView() {
		insertPendingOutboxMessage();
		OutboxMessage staleAttempt = startProcessingAttempt();
		makeProcessingAttemptStale();
		recoverStaleProcessingAttempt();
		startProcessingAttempt();
		OutboxMessagePublishProcessor processor = publishProcessor(message -> {
			throw new RuntimeException("rabbitmq unavailable");
		}, 1);

		publishInTransaction(processor, staleAttempt);

		assertCurrentProcessingAttempt("processing-token-002");
		assertThat(inspectionViewCount()).isZero();
	}

	@Test
	void currentPublishedResultUpdatesMatchingProcessingAttempt() {
		insertPendingOutboxMessage();
		OutboxMessage currentAttempt = startProcessingAttempt();
		OutboxMessagePublishProcessor processor = publishProcessor(message -> {
		}, 1);

		publishInTransaction(processor, currentAttempt);

		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM outbox_messages
						WHERE id = ?
						  AND status = ?
						  AND processing_started_at IS NULL
						  AND processing_token IS NULL
						  AND published_at = ?
						""",
				Integer.class,
				"message-001",
				OutboxMessageStatus.PUBLISHED.name(),
				Timestamp.from(PUBLISHED_AT)
		)).isEqualTo(1);
	}

	private OutboxMessage startProcessingAttempt() {
		return processingStartProcessor.start().getFirst();
	}

	private void recoverStaleProcessingAttempt() {
		recoveryProcessor.recover();
	}

	private void insertPendingOutboxMessage() {
		outboxMessageRepository.save(OutboxMessage.pending(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				PAYLOAD,
				"ordering.events",
				"inventory.reservation.required",
				OCCURRED_AT,
				CREATED_AT
		));
	}

	private void makeProcessingAttemptStale() {
		jdbcTemplate.update(
				"UPDATE outbox_messages SET processing_started_at = ? WHERE id = ?",
				Timestamp.from(STALE_PROCESSING_STARTED_AT),
				"message-001"
		);
	}

	private OutboxMessagePublishProcessor publishProcessor(
			OutboxMessagePublisher publisher,
			int maxPublishFailureCount
	) {
		return new OutboxMessagePublishProcessor(
				outboxMessageRepository,
				orderInspectionRepository,
				fixedOrderInspectionIdGenerator(),
				publisher,
				Clock.fixed(PUBLISHED_AT, ZoneOffset.UTC),
				maxPublishFailureCount
		);
	}

	private void publishInTransaction(OutboxMessagePublishProcessor processor, OutboxMessage message) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> processor.publishOne(message));
	}

	private static OrderInspectionIdGenerator fixedOrderInspectionIdGenerator() {
		return () -> "inspection-001";
	}

	private void assertCurrentProcessingAttempt(String processingToken) {
		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM outbox_messages
						WHERE id = ?
						  AND status = ?
						  AND processing_started_at IS NOT NULL
						  AND processing_token = ?
						  AND published_at IS NULL
						  AND publish_failure_count = 0
						  AND last_error IS NULL
						""",
				Integer.class,
				"message-001",
				OutboxMessageStatus.PROCESSING.name(),
				processingToken
		)).isEqualTo(1);
	}

	private int inspectionViewCount() {
		return jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM order_inspection_views",
				Integer.class
		);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class OutboxProcessingFencingIntegrationTestConfiguration {

		@Bean
		@Primary
		SequentialOutboxProcessingTokenGenerator predictableOutboxProcessingTokenGenerator() {
			return new SequentialOutboxProcessingTokenGenerator();
		}
	}

	private static class SequentialOutboxProcessingTokenGenerator implements OutboxProcessingTokenGenerator {

		private final AtomicInteger nextTokenNumber = new AtomicInteger(1);

		@Override
		public String generate() {
			return "processing-token-%03d".formatted(nextTokenNumber.getAndIncrement());
		}

		private void reset() {
			nextTokenNumber.set(1);
		}
	}
}
