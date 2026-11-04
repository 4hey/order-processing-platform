package io.github._hey.order_processing_platform.ordering.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.command.InvalidInventoryReservationResult;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationFailed;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationSucceeded;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.inbox.ProcessedMessage;
import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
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
import io.github._hey.order_processing_platform.ordering.domain.model.CancellationReason;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

class HandleInventoryReservationResultServiceTest {

	private static final Instant CREATED_AT = Instant.parse("2026-07-27T09:59:00Z");
	private static final Instant OCCURRED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant NOW = Instant.parse("2026-07-27T10:01:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final OrderId ORDER_ID = OrderId.of("order-001");

	@Test
	void succeededResultMarksItemsReservedSavesPaymentOutboxAndProcessedMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository(awaitingInventoryOrder(ORDER_ID));
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		InMemoryProcessedMessageRepository processedMessageRepository = new InMemoryProcessedMessageRepository();
		InMemoryOrderInspectionRepository inspectionRepository = new InMemoryOrderInspectionRepository();
		HandleInventoryReservationResultService service = service(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				inspectionRepository
		);

		service.handle(new InventoryReservationSucceeded("message-001", ORDER_ID.value(), OCCURRED_AT));

		assertThat(orderRepository.savedOrders)
				.singleElement()
				.satisfies(order -> assertThat(order.status()).isEqualTo(OrderStatus.AWAITING_PAYMENT_CONFIRMATION));
		assertThat(outboxMessageRepository.savedMessages)
				.singleElement()
				.satisfies(message -> {
					assertThat(message.eventType()).isEqualTo("PaymentConfirmationRequired");
					assertThat(message.aggregateId()).isEqualTo(ORDER_ID.value());
					assertThat(message.createdAt()).isEqualTo(NOW);
				});
		assertThat(processedMessageRepository.savedMessages)
				.singleElement()
				.satisfies(processedMessage -> {
					assertThat(processedMessage.messageId()).isEqualTo("message-001");
					assertThat(processedMessage.consumerName())
							.isEqualTo(HandleInventoryReservationResultService.CONSUMER_NAME);
					assertThat(processedMessage.messageType()).isEqualTo("InventoryReservationSucceeded");
					assertThat(processedMessage.aggregateId()).isEqualTo(ORDER_ID.value());
					assertThat(processedMessage.processedAt()).isEqualTo(NOW);
				});
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void failedResultCancelsOrderSavesOrderCancelledOutboxAndProcessedMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository(awaitingInventoryOrder(ORDER_ID));
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		InMemoryProcessedMessageRepository processedMessageRepository = new InMemoryProcessedMessageRepository();
		InMemoryOrderInspectionRepository inspectionRepository = new InMemoryOrderInspectionRepository();
		HandleInventoryReservationResultService service = service(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				inspectionRepository
		);

		service.handle(new InventoryReservationFailed("message-001", ORDER_ID.value(), OCCURRED_AT));

		assertThat(orderRepository.savedOrders)
				.singleElement()
				.satisfies(order -> {
					assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
					assertThat(order.cancellationReason()).isEqualTo(CancellationReason.INVENTORY_SHORTAGE);
				});
		assertThat(outboxMessageRepository.savedMessages)
				.singleElement()
				.satisfies(message -> assertThat(message.eventType()).isEqualTo("OrderCancelled"));
		assertThat(processedMessageRepository.savedMessages)
				.singleElement()
				.satisfies(processedMessage -> assertThat(processedMessage.messageType())
						.isEqualTo("InventoryReservationFailed"));
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void duplicateMessageIsSkipped() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository(awaitingInventoryOrder(ORDER_ID));
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		InMemoryProcessedMessageRepository processedMessageRepository = new InMemoryProcessedMessageRepository();
		processedMessageRepository.processedMessageIds.add(
				"message-001:" + HandleInventoryReservationResultService.CONSUMER_NAME
		);
		InMemoryOrderInspectionRepository inspectionRepository = new InMemoryOrderInspectionRepository();
		HandleInventoryReservationResultService service = service(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				inspectionRepository
		);

		service.handle(new InventoryReservationSucceeded("message-001", ORDER_ID.value(), OCCURRED_AT));

		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
		assertThat(processedMessageRepository.savedMessages).isEmpty();
		assertThat(inspectionRepository.savedViews).isEmpty();
	}

	@Test
	void invalidCommandRecordsInvalidInspectionAndProcessedMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		InMemoryProcessedMessageRepository processedMessageRepository = new InMemoryProcessedMessageRepository();
		InMemoryOrderInspectionRepository inspectionRepository = new InMemoryOrderInspectionRepository();
		HandleInventoryReservationResultService service = service(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				inspectionRepository
		);

		service.handle(new InvalidInventoryReservationResult(
				"message-001",
				null,
				"InventoryReservationSucceeded",
				"orderId is required"
		));

		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
		assertThat(inspectionRepository.savedViews)
				.singleElement()
				.satisfies(inspectionView -> {
					assertThat(inspectionView.issueType()).isEqualTo(IssueType.INVALID_MESSAGE);
					assertThat(inspectionView.orderId()).isNull();
					assertThat(inspectionView.issueReason()).isEqualTo("orderId is required");
					assertThat(inspectionView.messageId()).isEqualTo("message-001");
				});
		assertThat(processedMessageRepository.savedMessages)
				.singleElement()
				.satisfies(processedMessage -> assertThat(processedMessage.aggregateId()).isNull());
	}

	@Test
	void missingOrderRecordsInvalidInspectionAndProcessedMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		InMemoryProcessedMessageRepository processedMessageRepository = new InMemoryProcessedMessageRepository();
		InMemoryOrderInspectionRepository inspectionRepository = new InMemoryOrderInspectionRepository();
		HandleInventoryReservationResultService service = service(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				inspectionRepository
		);

		service.handle(new InventoryReservationSucceeded("message-001", ORDER_ID.value(), OCCURRED_AT));

		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
		assertThat(inspectionRepository.savedViews)
				.singleElement()
				.satisfies(inspectionView -> {
					assertThat(inspectionView.issueType()).isEqualTo(IssueType.INVALID_MESSAGE);
					assertThat(inspectionView.orderId()).isEqualTo(ORDER_ID.value());
					assertThat(inspectionView.issueReason())
							.isEqualTo("order not found for inventory reservation result");
				});
		assertThat(processedMessageRepository.savedMessages).hasSize(1);
	}

	@Test
	void conflictingStateRecordsConflictingInspectionAndProcessedMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository(cancelledOrder(ORDER_ID));
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		InMemoryProcessedMessageRepository processedMessageRepository = new InMemoryProcessedMessageRepository();
		InMemoryOrderInspectionRepository inspectionRepository = new InMemoryOrderInspectionRepository();
		HandleInventoryReservationResultService service = service(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				inspectionRepository
		);

		service.handle(new InventoryReservationSucceeded("message-001", ORDER_ID.value(), OCCURRED_AT));

		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
		assertThat(inspectionRepository.savedViews)
				.singleElement()
				.satisfies(inspectionView -> {
					assertThat(inspectionView.issueType()).isEqualTo(IssueType.CONFLICTING_MESSAGE);
					assertThat(inspectionView.orderId()).isEqualTo(ORDER_ID.value());
					assertThat(inspectionView.orderStatus()).isEqualTo(OrderStatus.CANCELLED.name());
					assertThat(inspectionView.issueReason()).isEqualTo("order must be awaiting inventory reservation");
				});
		assertThat(processedMessageRepository.savedMessages).hasSize(1);
	}

	@Test
	void rejectsNullCommand() {
		HandleInventoryReservationResultService service = service(
				new InMemoryProcessedMessageRepository(),
				new InMemoryOrderRepository(),
				new InMemoryOutboxMessageRepository(),
				new InMemoryOrderInspectionRepository()
		);

		assertThatThrownBy(() -> service.handle(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("command is required");
	}

	private static HandleInventoryReservationResultService service(
			InMemoryProcessedMessageRepository processedMessageRepository,
			InMemoryOrderRepository orderRepository,
			InMemoryOutboxMessageRepository outboxMessageRepository,
			InMemoryOrderInspectionRepository orderInspectionRepository
	) {
		return new HandleInventoryReservationResultService(
				processedMessageRepository,
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				orderInspectionRepository,
				new IncrementingInspectionIdGenerator(),
				FIXED_CLOCK
		);
	}

	private static OutboxMessageMapper outboxMessageMapper() {
		return new OutboxMessageMapper(new ClassNamePayloadSerializer(), new IncrementingOutboxMessageIdGenerator());
	}

	private static Order awaitingInventoryOrder(OrderId orderId) {
		Order order = Order.create(
				orderId,
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(2))),
				CREATED_AT
		);
		order.requestInventoryReservation(CREATED_AT);
		order.pullDomainEvents();
		return order;
	}

	private static Order cancelledOrder(OrderId orderId) {
		Order order = awaitingInventoryOrder(orderId);
		order.cancelDueToInventoryShortage(CREATED_AT);
		order.pullDomainEvents();
		return order;
	}

	private static class ClassNamePayloadSerializer implements OutboxPayloadSerializer {

		@Override
		public String serialize(OutboxPayload payload) {
			return "serialized-" + payload.getClass().getSimpleName();
		}
	}

	private static class IncrementingOutboxMessageIdGenerator implements OutboxMessageIdGenerator {

		private int count;

		@Override
		public String generate() {
			count++;
			return "outbox-message-%03d".formatted(count);
		}
	}

	private static class IncrementingInspectionIdGenerator implements OrderInspectionIdGenerator {

		private int count;

		@Override
		public String generate() {
			count++;
			return "inspection-%03d".formatted(count);
		}
	}

	private static class InMemoryProcessedMessageRepository implements ProcessedMessageRepository {

		private final Set<String> processedMessageIds = new HashSet<>();
		private final List<ProcessedMessage> savedMessages = new ArrayList<>();

		@Override
		public boolean exists(String messageId, String consumerName) {
			return processedMessageIds.contains(messageId + ":" + consumerName);
		}

		@Override
		public void save(ProcessedMessage processedMessage) {
			savedMessages.add(processedMessage);
			processedMessageIds.add(processedMessage.messageId() + ":" + processedMessage.consumerName());
		}
	}

	private static class InMemoryOrderRepository implements OrderRepository {

		private final List<Order> orders = new ArrayList<>();
		private final List<Order> savedOrders = new ArrayList<>();

		private InMemoryOrderRepository(Order... orders) {
			this.orders.addAll(List.of(orders));
		}

		@Override
		public Optional<Order> findById(OrderId orderId) {
			return orders.stream()
					.filter(order -> order.orderId().equals(orderId))
					.findFirst();
		}

		@Override
		public List<Order> findStuckOrderCandidates(java.util.Collection<OrderStatus> statuses, Instant cutoff, int limit) {
			return List.of();
		}

		@Override
		public void save(Order order) {
			savedOrders.add(order);
		}
	}

	private static class InMemoryOutboxMessageRepository implements OutboxMessageRepository {

		private final List<OutboxMessage> savedMessages = new ArrayList<>();

		@Override
		public void saveAll(List<OutboxMessage> messages) {
			savedMessages.addAll(messages);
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
			savedMessages.add(message);
		}

		@Override
		public boolean saveIfProcessingTokenMatches(OutboxMessage message, String expectedProcessingToken) {
			savedMessages.add(message);
			return true;
		}
	}

	private static class InMemoryOrderInspectionRepository implements OrderInspectionRepository {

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
			return savedViews.stream()
					.filter(inspectionView -> inspectionView.issueType() == IssueType.STUCK_ORDER)
					.filter(inspectionView -> !inspectionView.resolved())
					.toList();
		}
	}
}
