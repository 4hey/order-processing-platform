package io.github._hey.order_processing_platform.ordering.application.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

class StaleOutboxMessageRecoveryProcessorTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Instant NOW = Instant.parse("2026-07-27T10:07:00Z");
	private static final Duration PROCESSING_TIMEOUT = Duration.ofMinutes(5);
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final String PROCESSING_TOKEN = "processing-token-001";

	@Test
	void recoversStaleProcessingMessagesToPending() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(List.of(
				processingOutboxMessage("message-001"),
				processingOutboxMessage("message-002")
		));
		StaleOutboxMessageRecoveryProcessor processor = processor(repository);

		processor.recover();

		assertThat(repository.threshold).isEqualTo(NOW.minus(PROCESSING_TIMEOUT));
		assertThat(repository.limit).isEqualTo(10);
		assertThat(repository.savedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001", "message-002");
		assertThat(repository.savedMessages)
				.allSatisfy(message -> {
					assertThat(message.status()).isEqualTo(OutboxMessageStatus.PENDING);
					assertThat(message.processingStartedAt()).isNull();
					assertThat(message.processingToken()).isNull();
				});
	}

	@Test
	void worksWhenNoStaleProcessingMessagesExist() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(List.of());
		StaleOutboxMessageRecoveryProcessor processor = processor(repository);

		processor.recover();

		assertThat(repository.savedMessages).isEmpty();
	}

	@Test
	void rejectsNullRepository() {
		assertThatThrownBy(() -> new StaleOutboxMessageRecoveryProcessor(null, FIXED_CLOCK, PROCESSING_TIMEOUT, 10))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageRepository is required");
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new StaleOutboxMessageRecoveryProcessor(
				new FakeOutboxMessageRepository(List.of()),
				null,
				PROCESSING_TIMEOUT,
				10
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsNullProcessingTimeout() {
		assertThatThrownBy(() -> new StaleOutboxMessageRecoveryProcessor(
				new FakeOutboxMessageRepository(List.of()),
				FIXED_CLOCK,
				null,
				10
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("processingTimeout is required");
	}

	@Test
	void rejectsInvalidProcessingTimeout() {
		assertThatThrownBy(() -> new StaleOutboxMessageRecoveryProcessor(
				new FakeOutboxMessageRepository(List.of()),
				FIXED_CLOCK,
				Duration.ZERO,
				10
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("processingTimeout must be positive");
	}

	@Test
	void rejectsInvalidBatchSize() {
		assertThatThrownBy(() -> new StaleOutboxMessageRecoveryProcessor(
				new FakeOutboxMessageRepository(List.of()),
				FIXED_CLOCK,
				PROCESSING_TIMEOUT,
				0
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("batchSize must be greater than or equal to 1");
	}

	private static StaleOutboxMessageRecoveryProcessor processor(FakeOutboxMessageRepository repository) {
		return new StaleOutboxMessageRecoveryProcessor(repository, FIXED_CLOCK, PROCESSING_TIMEOUT, 10);
	}

	private static OutboxMessage processingOutboxMessage(String id) {
		return OutboxMessage.reconstruct(
				id,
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
				0,
				null
		);
	}

	private static class FakeOutboxMessageRepository implements OutboxMessageRepository {

		private final List<OutboxMessage> staleMessages;
		private final List<OutboxMessage> savedMessages = new ArrayList<>();
		private Instant threshold;
		private Integer limit;

		private FakeOutboxMessageRepository(List<OutboxMessage> staleMessages) {
			this.staleMessages = staleMessages;
		}

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			savedMessages.addAll(messages);
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit) {
			this.threshold = threshold;
			this.limit = limit;
			return staleMessages;
		}

		@Override
		public void save(OutboxMessage message) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean saveIfProcessingTokenMatches(OutboxMessage message, String expectedProcessingToken) {
			throw new UnsupportedOperationException();
		}
	}
}
