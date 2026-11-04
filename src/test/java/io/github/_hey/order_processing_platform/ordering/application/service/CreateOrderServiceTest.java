package io.github._hey.order_processing_platform.ordering.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.command.CreateOrderCommand;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageMapper;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OutboxPayload;
import io.github._hey.order_processing_platform.ordering.application.port.OrderIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxPayloadSerializer;
import io.github._hey.order_processing_platform.ordering.application.result.CreateOrderResult;
import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

class CreateOrderServiceTest {

	private static final Instant NOW = Instant.parse("2026-07-27T10:00:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final OrderId ORDER_ID = OrderId.of("order-001");

	@Test
	void orderCreationSavesOrderAndInventoryReservationRequiredOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);

		CreateOrderResult result = service.create(createOrderCommand());

		assertThat(result).isEqualTo(new CreateOrderResult(
				ORDER_ID.value(),
				OrderStatus.AWAITING_INVENTORY_RESERVATION.name()
		));
		assertThat(orderRepository.savedOrders)
				.singleElement()
				.satisfies(order -> {
					assertThat(order.orderId()).isEqualTo(ORDER_ID);
					assertThat(order.customerId()).isEqualTo(CustomerId.of("customer-001"));
					assertThat(order.paymentMethodId()).isEqualTo(PaymentMethodId.of("payment-method-001"));
					assertThat(order.orderLines()).containsExactly(
							OrderLine.of(ProductId.of("product-001"), Quantity.of(2)),
							OrderLine.of(ProductId.of("product-002"), Quantity.of(1))
					);
					assertThat(order.status()).isEqualTo(OrderStatus.AWAITING_INVENTORY_RESERVATION);
					assertThat(order.createdAt()).isEqualTo(NOW);
					assertThat(order.pullDomainEvents()).isEmpty();
				});
		assertThat(outboxMessageRepository.savedMessages)
				.singleElement()
				.satisfies(message -> {
					assertThat(message.id()).isEqualTo("outbox-message-001");
					assertThat(message.eventType()).isEqualTo("InventoryReservationRequired");
					assertThat(message.aggregateType()).isEqualTo("Order");
					assertThat(message.aggregateId()).isEqualTo(ORDER_ID.value());
					assertThat(message.exchange()).isEqualTo("ordering.events");
					assertThat(message.routingKey()).isEqualTo("inventory.reservation.required");
					assertThat(message.status()).isEqualTo(OutboxMessageStatus.PENDING);
					assertThat(message.occurredAt()).isEqualTo(NOW);
					assertThat(message.publishedAt()).isNull();
					assertThat(message.createdAt()).isEqualTo(NOW);
					assertThat(message.publishFailureCount()).isZero();
					assertThat(message.lastError()).isNull();
					assertThat(message.payload()).isEqualTo("serialized-InventoryReservationRequiredPayload");
				});
	}

	@Test
	void orderCreationDoesNotStoreOrderReceivedAsOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);

		service.create(createOrderCommand());

		assertThat(outboxMessageRepository.savedMessages)
				.extracting(OutboxMessage::eventType)
				.containsExactly("InventoryReservationRequired");
	}

	@Test
	void orderCreationStopsBeforeOutboxWhenOrderSaveFails() {
		FailingOrderRepository orderRepository = new FailingOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);

		assertThatThrownBy(() -> service.create(createOrderCommand()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("order save failed");
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	@Test
	void domainRuleViolationDoesNotSaveOrderOrOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);
		CreateOrderCommand command = new CreateOrderCommand(
				"customer-001",
				"payment-method-001",
				List.of(
						new CreateOrderCommand.OrderLineCommand("product-001", 1),
						new CreateOrderCommand.OrderLineCommand("product-001", 2)
				)
		);

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(DomainException.class)
				.hasMessage("duplicated productId is not allowed");
		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	@Test
	void quantityRuleViolationDoesNotSaveOrderOrOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);
		CreateOrderCommand command = new CreateOrderCommand(
				"customer-001",
				"payment-method-001",
				List.of(new CreateOrderCommand.OrderLineCommand("product-001", 0))
		);

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(DomainException.class)
				.hasMessage("quantity must be greater than or equal to 1");
		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	@Test
	void blankCustomerIdRuleViolationDoesNotSaveOrderOrOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);
		CreateOrderCommand command = new CreateOrderCommand(
				" ",
				"payment-method-001",
				List.of(new CreateOrderCommand.OrderLineCommand("product-001", 1))
		);

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(DomainException.class)
				.hasMessage("customerId is required");
		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	@Test
	void blankPaymentMethodIdRuleViolationDoesNotSaveOrderOrOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);
		CreateOrderCommand command = new CreateOrderCommand(
				"customer-001",
				" ",
				List.of(new CreateOrderCommand.OrderLineCommand("product-001", 1))
		);

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(DomainException.class)
				.hasMessage("paymentMethodId is required");
		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	@Test
	void blankProductIdRuleViolationDoesNotSaveOrderOrOutboxMessage() {
		InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				orderRepository,
				outboxMessageRepository,
				outboxMessageMapper(),
				FIXED_CLOCK
		);
		CreateOrderCommand command = new CreateOrderCommand(
				"customer-001",
				"payment-method-001",
				List.of(new CreateOrderCommand.OrderLineCommand(" ", 1))
		);

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(DomainException.class)
				.hasMessage("productId is required");
		assertThat(orderRepository.savedOrders).isEmpty();
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	@Test
	void rejectsNullOrderIdGenerator() {
		assertThatThrownBy(() -> new CreateOrderService(
				null,
				new InMemoryOrderRepository(),
				new InMemoryOutboxMessageRepository(),
				outboxMessageMapper(),
				FIXED_CLOCK
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderIdGenerator is required");
	}

	@Test
	void rejectsNullOrderRepository() {
		assertThatThrownBy(() -> new CreateOrderService(
				fixedOrderIdGenerator(),
				null,
				new InMemoryOutboxMessageRepository(),
				outboxMessageMapper(),
				FIXED_CLOCK
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderRepository is required");
	}

	@Test
	void rejectsNullOutboxMessageRepository() {
		assertThatThrownBy(() -> new CreateOrderService(
				fixedOrderIdGenerator(),
				new InMemoryOrderRepository(),
				null,
				outboxMessageMapper(),
				FIXED_CLOCK
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageRepository is required");
	}

	@Test
	void rejectsNullOutboxMessageMapper() {
		assertThatThrownBy(() -> new CreateOrderService(
				fixedOrderIdGenerator(),
				new InMemoryOrderRepository(),
				new InMemoryOutboxMessageRepository(),
				null,
				FIXED_CLOCK
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("outboxMessageMapper is required");
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new CreateOrderService(
				fixedOrderIdGenerator(),
				new InMemoryOrderRepository(),
				new InMemoryOutboxMessageRepository(),
				outboxMessageMapper(),
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsNullCommand() {
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				new InMemoryOrderRepository(),
				new InMemoryOutboxMessageRepository(),
				outboxMessageMapper(),
				FIXED_CLOCK
		);

		assertThatThrownBy(() -> service.create(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("command is required");
	}

	@Test
	void orderCreationRequiresOutboxMessagesBeforeSaveAll() {
		InMemoryOutboxMessageRepository outboxMessageRepository = new InMemoryOutboxMessageRepository();
		CreateOrderService service = new CreateOrderService(
				fixedOrderIdGenerator(),
				new InMemoryOrderRepository(),
				outboxMessageRepository,
				emptyOutboxMessageMapper(),
				FIXED_CLOCK
		);

		assertThatThrownBy(() -> service.create(createOrderCommand()))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("inventory reservation outbox message is required");
		assertThat(outboxMessageRepository.savedMessages).isEmpty();
	}

	private static CreateOrderCommand createOrderCommand() {
		return new CreateOrderCommand(
				"customer-001",
				"payment-method-001",
				List.of(
						new CreateOrderCommand.OrderLineCommand("product-001", 2),
						new CreateOrderCommand.OrderLineCommand("product-002", 1)
				)
		);
	}

	private static OrderIdGenerator fixedOrderIdGenerator() {
		return () -> ORDER_ID;
	}

	private static OutboxMessageMapper outboxMessageMapper() {
		return new OutboxMessageMapper(new ClassNamePayloadSerializer(), fixedOutboxMessageIdGenerator());
	}

	private static OutboxMessageIdGenerator fixedOutboxMessageIdGenerator() {
		return () -> "outbox-message-001";
	}

	private static OutboxMessageMapper emptyOutboxMessageMapper() {
		return new EmptyOutboxMessageMapper();
	}

	private static class ClassNamePayloadSerializer implements OutboxPayloadSerializer {

		@Override
		public String serialize(OutboxPayload payload) {
			return "serialized-" + payload.getClass().getSimpleName();
		}
	}

	private static class EmptyOutboxMessageMapper extends OutboxMessageMapper {

		private EmptyOutboxMessageMapper() {
			super(new ClassNamePayloadSerializer(), fixedOutboxMessageIdGenerator());
		}

		@Override
		public List<OutboxMessage> toOutboxMessages(List<DomainEvent> domainEvents, Instant createdAt) {
			return List.of();
		}
	}

	private static class InMemoryOrderRepository implements OrderRepository {

		private final List<Order> savedOrders = new ArrayList<>();

		@Override
		public Optional<Order> findById(OrderId orderId) {
			return savedOrders.stream()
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

	private static class FailingOrderRepository implements OrderRepository {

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
			throw new IllegalStateException("order save failed");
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
	}
