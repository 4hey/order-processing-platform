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
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

class OutboxPublisherTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T10:01:00Z");
	private static final Instant PROCESSING_STARTED_AT = Instant.parse("2026-07-27T10:02:00Z");
	private static final String PROCESSING_TOKEN = "processing-token-001";

	@Test
	void recoversStaleMessagesStartsProcessingAndPublishesMessagesInOrder() {
		List<String> calls = new ArrayList<>();
		CapturingStaleOutboxMessageRecoveryProcessor recoveryProcessor =
				new CapturingStaleOutboxMessageRecoveryProcessor(calls);
		CapturingOutboxMessageProcessingStartProcessor processingStartProcessor =
				new CapturingOutboxMessageProcessingStartProcessor(calls, List.of(
						processingOutboxMessage("message-001"),
						processingOutboxMessage("message-002")
				));
		CapturingOutboxMessagePublishProcessor publishProcessor =
				new CapturingOutboxMessagePublishProcessor(calls);
		OutboxPublisher outboxPublisher = new OutboxPublisher(
				recoveryProcessor,
				processingStartProcessor,
				publishProcessor
		);

		outboxPublisher.publishPendingMessages();

		assertThat(calls).containsExactly(
				"recovery",
				"processing-start",
				"publish:message-001",
				"publish:message-002"
		);
	}

	@Test
	void continuesPublishingRemainingMessagesAndThrowsFailedMessageIds() {
		List<String> calls = new ArrayList<>();
		CapturingStaleOutboxMessageRecoveryProcessor recoveryProcessor =
				new CapturingStaleOutboxMessageRecoveryProcessor(calls);
		CapturingOutboxMessageProcessingStartProcessor processingStartProcessor =
				new CapturingOutboxMessageProcessingStartProcessor(calls, List.of(
						processingOutboxMessage("message-001"),
						processingOutboxMessage("message-002"),
						processingOutboxMessage("message-003")
				));
		CapturingOutboxMessagePublishProcessor publishProcessor =
				new CapturingOutboxMessagePublishProcessor(calls, Set.of("message-001", "message-003"));
		OutboxPublisher outboxPublisher = new OutboxPublisher(
				recoveryProcessor,
				processingStartProcessor,
				publishProcessor
		);

		assertThatThrownBy(outboxPublisher::publishPendingMessages)
				.isInstanceOf(ApplicationException.class)
				.hasMessage("failed to process outbox messages: [message-001, message-003]")
				.hasCauseInstanceOf(ApplicationException.class)
				.hasRootCauseMessage("publish failed");

		assertThat(calls).containsExactly(
				"recovery",
				"processing-start",
				"publish:message-001",
				"publish:message-002",
				"publish:message-003"
		);
	}

	@Test
	void rejectsNullRecoveryProcessor() {
		assertThatThrownBy(() -> new OutboxPublisher(
				null,
				new CapturingOutboxMessageProcessingStartProcessor(new ArrayList<>(), List.of()),
				new CapturingOutboxMessagePublishProcessor(new ArrayList<>())
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("recoveryProcessor is required");
	}

	@Test
	void rejectsNullProcessingStartProcessor() {
		assertThatThrownBy(() -> new OutboxPublisher(
				new CapturingStaleOutboxMessageRecoveryProcessor(new ArrayList<>()),
				null,
				new CapturingOutboxMessagePublishProcessor(new ArrayList<>())
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("processingStartProcessor is required");
	}

	@Test
	void rejectsNullPublishProcessor() {
		assertThatThrownBy(() -> new OutboxPublisher(
				new CapturingStaleOutboxMessageRecoveryProcessor(new ArrayList<>()),
				new CapturingOutboxMessageProcessingStartProcessor(new ArrayList<>(), List.of()),
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("publishProcessor is required");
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

	private static class CapturingStaleOutboxMessageRecoveryProcessor extends StaleOutboxMessageRecoveryProcessor {

		private final List<String> calls;

		private CapturingStaleOutboxMessageRecoveryProcessor(List<String> calls) {
			super(new NoopOutboxMessageRepository(), Clock.systemUTC(), java.time.Duration.ofMinutes(5), 10);
			this.calls = calls;
		}

		@Override
		public void recover() {
			calls.add("recovery");
		}
	}

	private static class CapturingOutboxMessageProcessingStartProcessor extends OutboxMessageProcessingStartProcessor {

		private final List<String> calls;
		private final List<OutboxMessage> messages;

		private CapturingOutboxMessageProcessingStartProcessor(List<String> calls, List<OutboxMessage> messages) {
			super(new NoopOutboxMessageRepository(), () -> PROCESSING_TOKEN, Clock.systemUTC(), 10);
			this.calls = calls;
			this.messages = messages;
		}

		@Override
		public List<OutboxMessage> start() {
			calls.add("processing-start");
			return messages;
		}
	}

	private static class CapturingOutboxMessagePublishProcessor extends OutboxMessagePublishProcessor {

		private final List<String> calls;
		private final Set<String> failedMessageIds;

		private CapturingOutboxMessagePublishProcessor(List<String> calls) {
			this(calls, Set.of());
		}

		private CapturingOutboxMessagePublishProcessor(List<String> calls, Set<String> failedMessageIds) {
			super(
					new NoopOutboxMessageRepository(),
					new NoopOrderInspectionRepository(),
					new NoopOrderInspectionIdGenerator(),
					new NoopOutboxMessagePublisher(),
					Clock.systemUTC(),
					1
			);
			this.calls = calls;
			this.failedMessageIds = new HashSet<>(failedMessageIds);
		}

		@Override
		public void publishOne(OutboxMessage message) {
			calls.add("publish:" + message.id());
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
		public List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit) {
			return List.of();
		}

		@Override
		public void save(OutboxMessage message) {
		}

		@Override
		public boolean saveIfProcessingTokenMatches(OutboxMessage message, String expectedProcessingToken) {
			return true;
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
		public boolean existsUnresolvedIssue(OrderInspectionView inspectionView) {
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
