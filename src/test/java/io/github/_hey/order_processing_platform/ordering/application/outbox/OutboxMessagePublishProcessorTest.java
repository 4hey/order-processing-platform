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
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

class OutboxMessagePublishProcessorTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PUBLISHED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(PUBLISHED_AT, ZoneOffset.UTC);

	@Test
	void publishesMessageAndMarksItAsPublished() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = new OutboxMessagePublishProcessor(repository, publisher, FIXED_CLOCK, 3);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(publisher.publishedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001");
		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.PUBLISHED);
					assertThat(savedMessage.publishedAt()).isEqualTo(PUBLISHED_AT);
					assertThat(savedMessage.publishFailureCount()).isZero();
					assertThat(savedMessage.lastError()).isNull();
				});
	}

	@Test
	void recordsPublishFailureAndKeepsMessagePendingBeforeMaxPublishFailureCount() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = new OutboxMessagePublishProcessor(repository, publisher, FIXED_CLOCK, 3);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.PENDING);
					assertThat(savedMessage.publishedAt()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(1);
					assertThat(savedMessage.lastError()).isEqualTo("rabbitmq unavailable");
				});
	}

	@Test
	void recordsPublishFailureAsFailedWhenMaxPublishFailureCountReached() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = new OutboxMessagePublishProcessor(repository, publisher, FIXED_CLOCK, 3);
		OutboxMessage message = outboxMessageWithPublishFailureCount(2);

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.FAILED);
					assertThat(savedMessage.publishedAt()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(3);
					assertThat(savedMessage.lastError()).isEqualTo("rabbitmq unavailable");
				});
	}

	@Test
	void recordsPublishFailureAsFailedWhenMaxPublishFailureCountIsZero() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = new OutboxMessagePublishProcessor(repository, publisher, FIXED_CLOCK, 0);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.FAILED);
					assertThat(savedMessage.publishedAt()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(1);
					assertThat(savedMessage.lastError()).isEqualTo("rabbitmq unavailable");
				});
	}

	@Test
	void propagatesRepositorySaveFailureAfterPublishSuccess() {
		FailingSaveOutboxMessageRepository repository = new FailingSaveOutboxMessageRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = new OutboxMessagePublishProcessor(repository, publisher, FIXED_CLOCK, 3);
		OutboxMessage message = outboxMessage();

		assertThatThrownBy(() -> processor.publishOne(message))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outbox save failed");

		assertThat(publisher.publishedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001");
	}

	@Test
	void rejectsNullRepository() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				null,
				new CapturingOutboxMessagePublisher(),
				FIXED_CLOCK,
				3
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageRepository is required");
	}

	@Test
	void rejectsNullPublisher() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				new FakeOutboxMessageRepository(),
				null,
				FIXED_CLOCK,
				3
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessagePublisher is required");
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				new FakeOutboxMessageRepository(),
				new CapturingOutboxMessagePublisher(),
				null,
				3
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsInvalidMaxPublishFailureCount() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				new FakeOutboxMessageRepository(),
				new CapturingOutboxMessagePublisher(),
				FIXED_CLOCK,
				-1
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("maxPublishFailureCount must be greater than or equal to 0");
	}

	private static OutboxMessage outboxMessage() {
		return outboxMessageWithPublishFailureCount(0);
	}

	private static OutboxMessage outboxMessageWithPublishFailureCount(int publishFailureCount) {
		return OutboxMessage.reconstruct(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.PENDING,
				OCCURRED_AT,
				null,
				CREATED_AT,
				publishFailureCount,
				publishFailureCount == 0 ? null : "previous error"
		);
	}

	private static class FakeOutboxMessageRepository implements OutboxMessageRepository {

		private final List<OutboxMessage> savedMessages = new ArrayList<>();

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void save(OutboxMessage message) {
			savedMessages.add(message);
		}
	}

	private static class FailingSaveOutboxMessageRepository implements OutboxMessageRepository {

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void save(OutboxMessage message) {
			throw new ApplicationException("outbox save failed");
		}
	}

	private static class CapturingOutboxMessagePublisher implements OutboxMessagePublisher {

		private final List<OutboxMessage> publishedMessages = new ArrayList<>();

		@Override
		public void publish(OutboxMessage message) {
			publishedMessages.add(message);
		}
	}

	private static class FailingOutboxMessagePublisher implements OutboxMessagePublisher {

		@Override
		public void publish(OutboxMessage message) {
			throw new ApplicationException("rabbitmq unavailable");
		}
	}
}
