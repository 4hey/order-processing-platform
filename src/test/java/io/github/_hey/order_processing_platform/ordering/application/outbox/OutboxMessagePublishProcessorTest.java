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
import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

class OutboxMessagePublishProcessorTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:01:30Z");
	private static final Instant PUBLISHED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(PUBLISHED_AT, ZoneOffset.UTC);
	private static final String PROCESSING_TOKEN = "processing-token-001";

	@Test
	void publishesMessageAndMarksItAsPublished() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(publisher.publishedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001");
		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.PUBLISHED);
					assertThat(savedMessage.processingStartedAt()).isNull();
					assertThat(savedMessage.processingToken()).isNull();
					assertThat(savedMessage.publishedAt()).isEqualTo(PUBLISHED_AT);
					assertThat(savedMessage.publishFailureCount()).isZero();
					assertThat(savedMessage.lastError()).isNull();
				});
		assertThat(repository.expectedProcessingTokens).containsExactly(PROCESSING_TOKEN);
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void recordsPublishFailureAndKeepsMessagePendingBeforeMaxPublishFailureCount() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.PENDING);
					assertThat(savedMessage.processingStartedAt()).isNull();
					assertThat(savedMessage.processingToken()).isNull();
					assertThat(savedMessage.publishedAt()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(1);
					assertThat(savedMessage.lastError()).isEqualTo("rabbitmq unavailable");
				});
		assertThat(repository.expectedProcessingTokens).containsExactly(PROCESSING_TOKEN);
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void recordsPublishFailureAsFailedWhenMaxPublishFailureCountReached() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessageWithPublishFailureCount(2);

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.FAILED);
					assertThat(savedMessage.processingStartedAt()).isNull();
					assertThat(savedMessage.processingToken()).isNull();
					assertThat(savedMessage.publishedAt()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(3);
					assertThat(savedMessage.lastError()).isEqualTo("rabbitmq unavailable");
				});
		assertThat(repository.expectedProcessingTokens).containsExactly(PROCESSING_TOKEN);
		assertThat(inspectionRepository.savedViews)
				.singleElement()
				.satisfies(inspectionView -> {
					assertThat(inspectionView.issueType()).isEqualTo(IssueType.OUTBOX_PUBLISH_FAILED);
					assertThat(inspectionView.issueKey()).isEqualTo("message-001");
					assertThat(inspectionView.orderId()).isEqualTo("order-001");
					assertThat(inspectionView.orderStatus()).isNull();
					assertThat(inspectionView.eventType()).isEqualTo("InventoryReservationRequired");
					assertThat(inspectionView.outboxMessageId()).isEqualTo("message-001");
					assertThat(inspectionView.messageId()).isNull();
					assertThat(inspectionView.consumerName()).isNull();
					assertThat(inspectionView.publishFailureCount()).isEqualTo(3);
					assertThat(inspectionView.lastError()).isEqualTo("rabbitmq unavailable");
					assertThat(inspectionView.detectedAt()).isEqualTo(PUBLISHED_AT);
					assertThat(inspectionView.resolved()).isFalse();
					assertThat(inspectionView.resolvedAt()).isNull();
				});
	}

	@Test
	void doesNotRecordDuplicateInspectionViewWhenUnresolvedOutboxPublishFailedIssueAlreadyExists() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessageWithPublishFailureCount(2);
		inspectionRepository.savedViews.add(OrderInspectionView.outboxPublishFailed(
				"inspection-existing",
				outboxMessageWithPublishFailureCount(3),
				PUBLISHED_AT
		));

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.FAILED);
					assertThat(savedMessage.processingStartedAt()).isNull();
					assertThat(savedMessage.processingToken()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(3);
				});
		assertThat(inspectionRepository.savedViews)
				.singleElement()
				.extracting(OrderInspectionView::id)
				.isEqualTo("inspection-existing");
	}

	@Test
	void recordsPublishFailureAsFailedWhenMaxPublishFailureCountIsZero() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 0);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(repository.savedMessages)
				.singleElement()
				.satisfies(savedMessage -> {
					assertThat(savedMessage.status()).isEqualTo(OutboxMessageStatus.FAILED);
					assertThat(savedMessage.processingStartedAt()).isNull();
					assertThat(savedMessage.processingToken()).isNull();
					assertThat(savedMessage.publishedAt()).isNull();
					assertThat(savedMessage.publishFailureCount()).isEqualTo(1);
					assertThat(savedMessage.lastError()).isEqualTo("rabbitmq unavailable");
				});
		assertThat(inspectionRepository.savedViews)
				.singleElement()
				.extracting(OrderInspectionView::issueType)
				.isEqualTo(IssueType.OUTBOX_PUBLISH_FAILED);
	}

	@Test
	void propagatesRepositorySaveFailureAfterPublishSuccess() {
		FailingSaveOutboxMessageRepository repository = new FailingSaveOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessage();

		assertThatThrownBy(() -> processor.publishOne(message))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outbox save failed");

		assertThat(publisher.publishedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001");
	}

	@Test
	void ignoresPublishedResultWhenProcessingTokenNoLongerMatches() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(false);
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(publisher.publishedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001");
		assertThat(repository.savedMessages).isEmpty();
		assertThat(repository.expectedProcessingTokens).containsExactly(PROCESSING_TOKEN);
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void ignoresPublishFailureResultWhenProcessingTokenNoLongerMatches() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(false);
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessage();

		processor.publishOne(message);

		assertThat(repository.savedMessages).isEmpty();
		assertThat(repository.expectedProcessingTokens).containsExactly(PROCESSING_TOKEN);
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void doesNotSaveInspectionViewForFailedStaleProcessingAttempt() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(false);
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		FailingOutboxMessagePublisher publisher = new FailingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);
		OutboxMessage message = outboxMessageWithPublishFailureCount(2);

		processor.publishOne(message);

		assertThat(repository.savedMessages).isEmpty();
		assertThat(repository.expectedProcessingTokens).containsExactly(PROCESSING_TOKEN);
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void rejectsNullOutboxMessage() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);

		assertThatThrownBy(() -> processor.publishOne(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessage is required");

		assertThat(publisher.publishedMessages).isEmpty();
		assertThat(repository.savedMessages).isEmpty();
	}

	@Test
	void rejectsOutboxMessageThatIsNotProcessing() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository();
		FakeOrderInspectionRepository inspectionRepository = new FakeOrderInspectionRepository();
		CapturingOutboxMessagePublisher publisher = new CapturingOutboxMessagePublisher();
		OutboxMessagePublishProcessor processor = processor(repository, inspectionRepository, publisher, 3);

		assertThatThrownBy(() -> processor.publishOne(publishedOutboxMessage()))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessage must be processing");

		assertThat(publisher.publishedMessages).isEmpty();
		assertThat(repository.savedMessages).isEmpty();
	}

	@Test
	void rejectsNullRepository() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				null,
				new FakeOrderInspectionRepository(),
				fixedOrderInspectionIdGenerator(),
				new CapturingOutboxMessagePublisher(),
				FIXED_CLOCK,
				3
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageRepository is required");
	}

	@Test
	void rejectsNullOrderInspectionRepository() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				new FakeOutboxMessageRepository(),
				null,
				fixedOrderInspectionIdGenerator(),
				new CapturingOutboxMessagePublisher(),
				FIXED_CLOCK,
				3
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderInspectionRepository is required");
	}

	@Test
	void rejectsNullOrderInspectionIdGenerator() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				new FakeOutboxMessageRepository(),
				new FakeOrderInspectionRepository(),
				null,
				new CapturingOutboxMessagePublisher(),
				FIXED_CLOCK,
				3
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderInspectionIdGenerator is required");
	}

	@Test
	void rejectsNullPublisher() {
		assertThatThrownBy(() -> new OutboxMessagePublishProcessor(
				new FakeOutboxMessageRepository(),
				new FakeOrderInspectionRepository(),
				fixedOrderInspectionIdGenerator(),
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
				new FakeOrderInspectionRepository(),
				fixedOrderInspectionIdGenerator(),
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
				new FakeOrderInspectionRepository(),
				fixedOrderInspectionIdGenerator(),
				new CapturingOutboxMessagePublisher(),
				FIXED_CLOCK,
				-1
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("maxPublishFailureCount must be greater than or equal to 0");
	}

	private static OutboxMessagePublishProcessor processor(
			OutboxMessageRepository outboxMessageRepository,
			OrderInspectionRepository orderInspectionRepository,
			OutboxMessagePublisher outboxMessagePublisher,
			int maxPublishFailureCount
	) {
		return new OutboxMessagePublishProcessor(
				outboxMessageRepository,
				orderInspectionRepository,
				fixedOrderInspectionIdGenerator(),
				outboxMessagePublisher,
				FIXED_CLOCK,
				maxPublishFailureCount
		);
	}

	private static OrderInspectionIdGenerator fixedOrderInspectionIdGenerator() {
		return () -> "inspection-001";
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
				OutboxMessageStatus.PROCESSING,
				OCCURRED_AT,
				PROCESSING_STARTED_AT,
				PROCESSING_TOKEN,
				null,
				CREATED_AT,
				publishFailureCount,
				publishFailureCount == 0 ? null : "previous error"
		);
	}

	private static OutboxMessage publishedOutboxMessage() {
		return OutboxMessage.reconstruct(
				"message-001",
				"InventoryReservationRequired",
				"Order",
				"order-001",
				"{\"orderId\":\"order-001\"}",
				"ordering.events",
				"inventory.reservation.required",
				OutboxMessageStatus.PUBLISHED,
				OCCURRED_AT,
				null,
				null,
				PUBLISHED_AT,
				CREATED_AT,
				0,
				null
		);
	}

	private static class FakeOutboxMessageRepository implements OutboxMessageRepository {

		private final List<OutboxMessage> savedMessages = new ArrayList<>();
		private final List<String> expectedProcessingTokens = new ArrayList<>();
		private final boolean saveResult;

		private FakeOutboxMessageRepository() {
			this(true);
		}

		private FakeOutboxMessageRepository(boolean saveResult) {
			this.saveResult = saveResult;
		}

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			throw new UnsupportedOperationException();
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
			expectedProcessingTokens.add(expectedProcessingToken);
			if (saveResult) {
				savedMessages.add(message);
			}
			return saveResult;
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
		public List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void save(OutboxMessage message) {
			throw new ApplicationException("outbox save failed");
		}

		@Override
		public boolean saveIfProcessingTokenMatches(OutboxMessage message, String expectedProcessingToken) {
			throw new ApplicationException("outbox save failed");
		}
	}

	private static class FakeOrderInspectionRepository implements OrderInspectionRepository {

		private final List<OrderInspectionView> savedViews = new ArrayList<>();

		@Override
		public void save(OrderInspectionView inspectionView) {
			savedViews.add(inspectionView);
		}

		@Override
		public boolean existsUnresolvedIssue(OrderInspectionView inspectionView) {
			return savedViews.stream()
					.anyMatch(savedView -> savedView.issueType() == inspectionView.issueType()
							&& savedView.issueKey().equals(inspectionView.issueKey())
							&& !savedView.resolved());
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return List.of();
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
			throw new RuntimeException("rabbitmq unavailable");
		}
	}
}
