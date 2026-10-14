package io.github._hey.order_processing_platform.ordering.application.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxProcessingTokenGenerator;

class OutboxMessageProcessingStartProcessorTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(PROCESSING_STARTED_AT, ZoneOffset.UTC);

	@Test
	void startsProcessingPendingMessagesAndReturnsThem() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(List.of(
				pendingOutboxMessage("message-001"),
				pendingOutboxMessage("message-002")
		));
		OutboxMessageProcessingStartProcessor processor = processor(repository);

		List<OutboxMessage> messages = processor.start();

		assertThat(repository.limit).isEqualTo(10);
		assertThat(repository.savedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001", "message-002");
		assertThat(repository.savedMessages)
				.allSatisfy(message -> {
					assertThat(message.status()).isEqualTo(OutboxMessageStatus.PROCESSING);
					assertThat(message.processingStartedAt()).isEqualTo(PROCESSING_STARTED_AT);
				});
		assertThat(repository.savedMessages)
				.extracting(OutboxMessage::processingToken)
				.containsExactly("processing-token-001", "processing-token-002");
		assertThat(messages).isEqualTo(repository.savedMessages);
	}

	@Test
	void worksWhenNoPendingMessagesExist() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(List.of());
		OutboxMessageProcessingStartProcessor processor = processor(repository);

		List<OutboxMessage> messages = processor.start();

		assertThat(messages).isEmpty();
		assertThat(repository.savedMessages).isEmpty();
	}

	@Test
	void rejectsNullRepository() {
		assertThatThrownBy(() -> new OutboxMessageProcessingStartProcessor(
				null,
				new SequentialProcessingTokenGenerator(),
				FIXED_CLOCK,
				10
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageRepository is required");
	}

	@Test
	void rejectsNullProcessingTokenGenerator() {
		assertThatThrownBy(() -> new OutboxMessageProcessingStartProcessor(
				new FakeOutboxMessageRepository(List.of()),
				null,
				FIXED_CLOCK,
				10
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("processingTokenGenerator is required");
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new OutboxMessageProcessingStartProcessor(
				new FakeOutboxMessageRepository(List.of()),
				new SequentialProcessingTokenGenerator(),
				null,
				10
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsInvalidBatchSize() {
		assertThatThrownBy(() -> new OutboxMessageProcessingStartProcessor(
				new FakeOutboxMessageRepository(List.of()),
				new SequentialProcessingTokenGenerator(),
				FIXED_CLOCK,
				0
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("batchSize must be greater than or equal to 1");
	}

	private static OutboxMessageProcessingStartProcessor processor(FakeOutboxMessageRepository repository) {
		return new OutboxMessageProcessingStartProcessor(
				repository,
				new SequentialProcessingTokenGenerator(),
				FIXED_CLOCK,
				10
		);
	}

	private static OutboxMessage pendingOutboxMessage(String id) {
		return OutboxMessage.pending(
				id,
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OCCURRED_AT,
				CREATED_AT
		);
	}

	private static class FakeOutboxMessageRepository implements OutboxMessageRepository {

		private final List<OutboxMessage> pendingMessages;
		private final List<OutboxMessage> savedMessages = new ArrayList<>();
		private Integer limit;

		private FakeOutboxMessageRepository(List<OutboxMessage> pendingMessages) {
			this.pendingMessages = pendingMessages;
		}

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			savedMessages.addAll(messages);
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			this.limit = limit;
			return pendingMessages;
		}

		@Override
		public List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit) {
			throw new UnsupportedOperationException();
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

	private static class SequentialProcessingTokenGenerator implements OutboxProcessingTokenGenerator {

		private int nextTokenNumber = 1;

		@Override
		public String generate() {
			return "processing-token-%03d".formatted(nextTokenNumber++);
		}
	}
}
