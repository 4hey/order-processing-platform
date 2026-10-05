package io.github._hey.order_processing_platform.ordering.application.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

class OutboxPublisherTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");

	@Test
	void publishesPendingMessagesThroughProcessor() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(List.of(
				outboxMessage("message-001"),
				outboxMessage("message-002")
		));
		CapturingOutboxMessagePublishProcessor processor = new CapturingOutboxMessagePublishProcessor();
		OutboxPublisher outboxPublisher = new OutboxPublisher(repository, processor, 10);

		outboxPublisher.publishPendingMessages();

		assertThat(repository.limit).isEqualTo(10);
		assertThat(processor.processedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001", "message-002");
	}

	@Test
	void continuesPublishingRemainingMessagesAndThrowsFailedMessageIds() {
		FakeOutboxMessageRepository repository = new FakeOutboxMessageRepository(List.of(
				outboxMessage("message-001"),
				outboxMessage("message-002"),
				outboxMessage("message-003")
		));
		CapturingOutboxMessagePublishProcessor processor = new CapturingOutboxMessagePublishProcessor(
				Set.of("message-001", "message-003")
		);
		OutboxPublisher outboxPublisher = new OutboxPublisher(repository, processor, 10);

		assertThatThrownBy(outboxPublisher::publishPendingMessages)
				.isInstanceOf(ApplicationException.class)
				.hasMessage("failed to process outbox messages: [message-001, message-003]")
				.hasCauseInstanceOf(ApplicationException.class)
				.hasRootCauseMessage("publish failed");

		assertThat(processor.processedMessages)
				.extracting(OutboxMessage::id)
				.containsExactly("message-001", "message-002", "message-003");
	}

	@Test
	void rejectsNullRepository() {
		assertThatThrownBy(() -> new OutboxPublisher(null, new CapturingOutboxMessagePublishProcessor(), 10))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageRepository is required");
	}

	@Test
	void rejectsNullProcessor() {
		assertThatThrownBy(() -> new OutboxPublisher(new FakeOutboxMessageRepository(List.of()), null, 10))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("processor is required");
	}

	@Test
	void rejectsInvalidBatchSize() {
		assertThatThrownBy(() -> new OutboxPublisher(
				new FakeOutboxMessageRepository(List.of()),
				new CapturingOutboxMessagePublishProcessor(),
				0
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("batchSize must be greater than or equal to 1");
	}

	private static OutboxMessage outboxMessage(String id) {
		return OutboxMessage.reconstruct(
				id,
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
				0,
				null
		);
	}

	private static class FakeOutboxMessageRepository implements OutboxMessageRepository {

		private final List<OutboxMessage> pendingMessages;
		private Integer limit;

		private FakeOutboxMessageRepository(List<OutboxMessage> pendingMessages) {
			this.pendingMessages = pendingMessages;
		}

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			this.limit = limit;
			return pendingMessages;
		}

		@Override
		public void save(OutboxMessage message) {
			throw new UnsupportedOperationException();
		}
	}

	private static class CapturingOutboxMessagePublishProcessor extends OutboxMessagePublishProcessor {

		private final Set<String> failedMessageIds;
		private final List<OutboxMessage> processedMessages = new ArrayList<>();

		private CapturingOutboxMessagePublishProcessor() {
			this(Set.of());
		}

		private CapturingOutboxMessagePublishProcessor(Set<String> failedMessageIds) {
			super(
					new NoopOutboxMessageRepository(),
					new NoopOrderInspectionRepository(),
					new NoopOrderInspectionIdGenerator(),
					new NoopOutboxMessagePublisher(),
					Clock.systemUTC(),
					1
			);
			this.failedMessageIds = new HashSet<>(failedMessageIds);
		}

		@Override
		public void publishOne(OutboxMessage message) {
			processedMessages.add(message);
			if (failedMessageIds.contains(message.id())) {
				throw new ApplicationException("publish failed");
			}
		}
	}

	private static class NoopOutboxMessageRepository implements OutboxMessageRepository {

		@Override
		public void saveAll(List<OutboxMessage> messages) {
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			return List.of();
		}

		@Override
		public void save(OutboxMessage message) {
		}
	}

	private static class NoopOutboxMessagePublisher implements OutboxMessagePublisher {

		@Override
		public void publish(OutboxMessage message) {
		}
	}

	private static class NoopOrderInspectionRepository implements OrderInspectionRepository {

		@Override
		public void save(OrderInspectionView inspectionView) {
		}

		@Override
		public boolean existsUnresolvedIssue(IssueType issueType, String issueKey) {
			return false;
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return List.of();
		}
	}

	private static class NoopOrderInspectionIdGenerator implements OrderInspectionIdGenerator {

		@Override
		public String generate() {
			return "inspection-001";
		}
	}
}
