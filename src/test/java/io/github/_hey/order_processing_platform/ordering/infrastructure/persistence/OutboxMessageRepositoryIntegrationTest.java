package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

@SpringBootTest
@Testcontainers
class OutboxMessageRepositoryIntegrationTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant CREATED_AT_2 = Instant.parse("2026-07-27T10:02:00Z");
	private static final Instant CREATED_AT_3 = Instant.parse("2026-07-27T10:03:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:04:00Z");
	private static final Instant PROCESSING_STARTED_AT_2 = Instant.parse("2026-07-27T10:05:00Z");
	private static final Instant PROCESSING_STARTED_AT_3 = Instant.parse("2026-07-27T10:06:00Z");
	private static final Instant THRESHOLD = Instant.parse("2026-07-27T10:06:30Z");
	private static final Instant PUBLISHED_AT = Instant.parse("2026-07-27T10:07:00Z");
	private static final String PAYLOAD = "{\"messageId\":\"message-001\",\"orderId\":\"order-001\",\"orderLines\":[],\"occurredAt\":\"2026-07-27T10:00:00Z\"}";

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private OutboxMessageRepository outboxMessageRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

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
	void findsPendingMessagesForProcessingByCreatedAtWithinLimit() {
		insertOutboxMessage("message-003", OutboxMessageStatus.PENDING, CREATED_AT_3, null);
		insertOutboxMessage("message-001", OutboxMessageStatus.PENDING, CREATED_AT, null);
		insertOutboxMessage("message-002", OutboxMessageStatus.PENDING, CREATED_AT_2, null);
		insertOutboxMessage("message-published", OutboxMessageStatus.PUBLISHED, CREATED_AT, null);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		List<OutboxMessage> messages = transaction.execute(status ->
				outboxMessageRepository.findPendingMessages(2));

		assertThat(messages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001", "message-002");
	}

	@Test
	void skipsLockedPendingRowsAndDoesNotConsumeThemInLimit() throws Exception {
		insertOutboxMessage("message-001", OutboxMessageStatus.PENDING, CREATED_AT, null);
		insertOutboxMessage("message-002", OutboxMessageStatus.PENDING, CREATED_AT_2, null);
		insertOutboxMessage("message-003", OutboxMessageStatus.PENDING, CREATED_AT_3, null);

		List<String> ids = findWhileFirstRowIsLocked(
				() -> outboxMessageRepository.findPendingMessages(1),
				() -> outboxMessageRepository.findPendingMessages(2)
		);

		assertThat(ids).containsExactly("message-002", "message-003");
	}

	@Test
	void findsStaleProcessingMessagesForRecoveryByProcessingStartedAtWithinLimit() {
		insertOutboxMessage("message-003", OutboxMessageStatus.PROCESSING, CREATED_AT_3, PROCESSING_STARTED_AT_3);
		insertOutboxMessage("message-001", OutboxMessageStatus.PROCESSING, CREATED_AT, PROCESSING_STARTED_AT);
		insertOutboxMessage("message-002", OutboxMessageStatus.PROCESSING, CREATED_AT_2, PROCESSING_STARTED_AT_2);
		insertOutboxMessage("message-fresh", OutboxMessageStatus.PROCESSING, CREATED_AT, THRESHOLD);
		insertOutboxMessage("message-pending", OutboxMessageStatus.PENDING, CREATED_AT, null);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		List<OutboxMessage> messages = transaction.execute(status ->
				outboxMessageRepository.findStaleProcessingMessages(THRESHOLD, 2));

		assertThat(messages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001", "message-002");
	}

	@Test
	void skipsLockedStaleProcessingRowsAndDoesNotConsumeThemInLimit() throws Exception {
		insertOutboxMessage("message-001", OutboxMessageStatus.PROCESSING, CREATED_AT, PROCESSING_STARTED_AT);
		insertOutboxMessage("message-002", OutboxMessageStatus.PROCESSING, CREATED_AT_2, PROCESSING_STARTED_AT_2);
		insertOutboxMessage("message-003", OutboxMessageStatus.PROCESSING, CREATED_AT_3, PROCESSING_STARTED_AT_3);

		List<String> ids = findWhileFirstRowIsLocked(
				() -> outboxMessageRepository.findStaleProcessingMessages(THRESHOLD, 1),
				() -> outboxMessageRepository.findStaleProcessingMessages(THRESHOLD, 2)
		);

		assertThat(ids).containsExactly("message-002", "message-003");
	}

	@Test
	void savesProcessingResultWhenProcessingTokenMatches() {
		insertOutboxMessage("message-001", OutboxMessageStatus.PROCESSING, CREATED_AT, PROCESSING_STARTED_AT);
		OutboxMessage message = processingOutboxMessage("message-001", processingToken("message-001"));
		message.markPublished(PUBLISHED_AT);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		boolean saved = transaction.execute(status ->
				outboxMessageRepository.saveIfProcessingTokenMatches(message, processingToken("message-001")));

		assertThat(saved).isTrue();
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

	@Test
	void doesNotSaveProcessingResultWhenProcessingTokenDoesNotMatch() {
		insertOutboxMessage("message-001", OutboxMessageStatus.PROCESSING, CREATED_AT, PROCESSING_STARTED_AT);
		OutboxMessage message = processingOutboxMessage("message-001", "stale-token");
		message.markPublished(PUBLISHED_AT);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		boolean saved = transaction.execute(status ->
				outboxMessageRepository.saveIfProcessingTokenMatches(message, "stale-token"));

		assertThat(saved).isFalse();
		assertProcessingMessage("message-001", PROCESSING_STARTED_AT, processingToken("message-001"), 0, null);
	}

	private List<String> findWhileFirstRowIsLocked(
			Query lockedQuery,
			Query concurrentQuery
	) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(2);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try {
			Future<List<String>> lockingFuture = executor.submit(() -> transaction.execute(status -> {
				List<OutboxMessage> messages = lockedQuery.find();
				locked.countDown();
				await(release);
				return ids(messages);
			}));
			assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();

			Future<List<String>> concurrentFuture = executor.submit(() -> transaction.execute(status ->
					ids(concurrentQuery.find())));
			List<String> ids = concurrentFuture.get(2, TimeUnit.SECONDS);

			release.countDown();
			lockingFuture.get(5, TimeUnit.SECONDS);
			return ids;
		} finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(5, TimeUnit.SECONDS)) {
				throw new AssertionError("timed out waiting for latch");
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new AssertionError("interrupted while waiting for latch", exception);
		}
	}

	private static List<String> ids(List<OutboxMessage> messages) {
		return messages.stream()
				.map(OutboxMessage::id)
				.toList();
	}

	private OutboxMessage processingOutboxMessage(String id, String processingToken) {
		return OutboxMessage.reconstruct(
				id,
				"InventoryReservationRequired",
				"Order",
				"order-001",
				PAYLOAD,
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.PROCESSING,
				OCCURRED_AT,
				PROCESSING_STARTED_AT,
				processingToken,
				null,
				CREATED_AT,
				0,
				null
		);
	}

	private void assertProcessingMessage(
			String id,
			Instant processingStartedAt,
			String processingToken,
			int publishFailureCount,
			String lastError
	) {
		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM outbox_messages
						WHERE id = ?
						  AND status = ?
						  AND processing_started_at = ?
						  AND processing_token = ?
						  AND published_at IS NULL
						  AND publish_failure_count = ?
						  AND last_error IS NOT DISTINCT FROM ?
						""",
				Integer.class,
				id,
				OutboxMessageStatus.PROCESSING.name(),
				Timestamp.from(processingStartedAt),
				processingToken,
				publishFailureCount,
				lastError
		)).isEqualTo(1);
	}

	private void insertOutboxMessage(
			String id,
			OutboxMessageStatus status,
			Instant createdAt,
			Instant processingStartedAt
	) {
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
				status == OutboxMessageStatus.PROCESSING ? processingToken(id) : null,
				status == OutboxMessageStatus.PUBLISHED ? Timestamp.from(createdAt) : null,
				Timestamp.from(createdAt),
				status == OutboxMessageStatus.FAILED ? 1 : 0,
				status == OutboxMessageStatus.FAILED ? "previous error" : null
		);
	}

	private static String processingToken(String id) {
		return "processing-token-" + id;
	}

	@FunctionalInterface
	private interface Query {

		List<OutboxMessage> find();
	}
}
