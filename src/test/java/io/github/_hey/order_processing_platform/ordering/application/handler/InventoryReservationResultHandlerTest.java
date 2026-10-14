package io.github._hey.order_processing_platform.ordering.application.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationSucceeded;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.inbox.ProcessedMessage;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageMapper;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OutboxPayload;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxPayloadSerializer;
import io.github._hey.order_processing_platform.ordering.application.port.ProcessedMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.retry.OptimisticLockRetryExecutor;
import io.github._hey.order_processing_platform.ordering.application.service.HandleInventoryReservationResultService;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;

class InventoryReservationResultHandlerTest {

	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(OCCURRED_AT, ZoneOffset.UTC);

	@Test
	void delegatesHandlingToRetryExecutor() {
		CapturingOptimisticLockRetryExecutor retryExecutor = new CapturingOptimisticLockRetryExecutor();
		CapturingService service = new CapturingService();
		InventoryReservationResultHandler handler = new InventoryReservationResultHandler(retryExecutor, service);
		InventoryReservationSucceeded command = new InventoryReservationSucceeded(
				"message-001",
				"order-001",
				OCCURRED_AT
		);

		handler.handle(command);

		assertThat(retryExecutor.executeCount).isEqualTo(1);
		assertThat(service.handledCommands).containsExactly(command);
	}

	@Test
	void rejectsNullRetryExecutor() {
		assertThatThrownBy(() -> new InventoryReservationResultHandler(null, new CapturingService()))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("optimisticLockRetryExecutor is required");
	}

	@Test
	void rejectsNullService() {
		assertThatThrownBy(() -> new InventoryReservationResultHandler(
				new CapturingOptimisticLockRetryExecutor(),
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("handleInventoryReservationResultService is required");
	}

	@Test
	void rejectsNullCommand() {
		InventoryReservationResultHandler handler = new InventoryReservationResultHandler(
				new CapturingOptimisticLockRetryExecutor(),
				new CapturingService()
		);

		assertThatThrownBy(() -> handler.handle(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("command is required");
	}

	private static class CapturingOptimisticLockRetryExecutor extends OptimisticLockRetryExecutor {

		private int executeCount;

		private CapturingOptimisticLockRetryExecutor() {
			super(1);
		}

		@Override
		public void execute(Runnable operation) {
			executeCount++;
			operation.run();
		}
	}

	private static class CapturingService extends HandleInventoryReservationResultService {

		private final List<InventoryReservationResultCommand> handledCommands = new ArrayList<>();

		private CapturingService() {
			super(
					new NoopProcessedMessageRepository(),
					new NoopOrderRepository(),
					new NoopOutboxMessageRepository(),
					new OutboxMessageMapper(new NoopPayloadSerializer(), fixedOutboxMessageIdGenerator()),
					new NoopOrderInspectionRepository(),
					() -> "inspection-001",
					FIXED_CLOCK
			);
		}

		@Override
		public void handle(InventoryReservationResultCommand command) {
			handledCommands.add(command);
		}
	}

	private static OutboxMessageIdGenerator fixedOutboxMessageIdGenerator() {
		return () -> "outbox-message-001";
	}

	private static class NoopProcessedMessageRepository implements ProcessedMessageRepository {

		@Override
		public boolean exists(String messageId, String consumerName) {
			return false;
		}

		@Override
		public void save(ProcessedMessage processedMessage) {
		}
	}

	private static class NoopOrderRepository implements OrderRepository {

		@Override
		public Optional<Order> findById(OrderId orderId) {
			return Optional.empty();
		}

		@Override
		public List<Order> findStuckOrderCandidates(java.util.Collection<OrderStatus> statuses, Instant cutoff, int limit) {
			return List.of();
		}

		@Override
		public void save(Order order) {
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

	private static class NoopPayloadSerializer implements OutboxPayloadSerializer {

		@Override
		public String serialize(OutboxPayload payload) {
			return "{}";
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
}
