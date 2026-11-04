package io.github._hey.order_processing_platform.ordering.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.command.CreateOrderCommand;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageMapper;
import io.github._hey.order_processing_platform.ordering.application.port.OrderIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.result.CreateOrderResult;
import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

@Service
public class CreateOrderService {

	private final OrderIdGenerator orderIdGenerator;
	private final OrderRepository orderRepository;
	private final OutboxMessageRepository outboxMessageRepository;
	private final OutboxMessageMapper outboxMessageMapper;
	private final Clock clock;

	public CreateOrderService(
			OrderIdGenerator orderIdGenerator,
			OrderRepository orderRepository,
			OutboxMessageRepository outboxMessageRepository,
			OutboxMessageMapper outboxMessageMapper,
			Clock clock
	) {
		validateOrderIdGenerator(orderIdGenerator);
		validateOrderRepository(orderRepository);
		validateOutboxMessageRepository(outboxMessageRepository);
		validateOutboxMessageMapper(outboxMessageMapper);
		validateClock(clock);

		this.orderIdGenerator = orderIdGenerator;
		this.orderRepository = orderRepository;
		this.outboxMessageRepository = outboxMessageRepository;
		this.outboxMessageMapper = outboxMessageMapper;
		this.clock = clock;
	}

	@Transactional
	public CreateOrderResult create(CreateOrderCommand command) {
		validateCommand(command);

		Instant createdAt = Instant.now(clock);
		OrderId orderId = orderIdGenerator.generate();
		Order order = Order.create(
				orderId,
				CustomerId.of(command.customerId()),
				PaymentMethodId.of(command.paymentMethodId()),
				toOrderLines(command.orderLines()),
				createdAt
		);
		Instant requestedAt = Instant.now(clock);
		order.requestInventoryReservation(requestedAt);

		orderRepository.save(order);

		List<DomainEvent> domainEvents = order.pullDomainEvents();
		Instant outboxCreatedAt = Instant.now(clock);
		List<OutboxMessage> outboxMessages = outboxMessageMapper.toOutboxMessages(domainEvents, outboxCreatedAt);
		validateOutboxMessages(outboxMessages);
		outboxMessageRepository.saveAll(outboxMessages);

		return new CreateOrderResult(order.orderId().value(), order.status().name());
	}

	private List<OrderLine> toOrderLines(List<CreateOrderCommand.OrderLineCommand> orderLines) {
		return orderLines.stream()
				.map(orderLine -> OrderLine.of(ProductId.of(orderLine.productId()), Quantity.of(orderLine.quantity())))
				.toList();
	}

	private static void validateOrderIdGenerator(OrderIdGenerator orderIdGenerator) {
		if (orderIdGenerator == null) {
			throw new ApplicationException("orderIdGenerator is required");
		}
	}

	private static void validateOrderRepository(OrderRepository orderRepository) {
		if (orderRepository == null) {
			throw new ApplicationException("orderRepository is required");
		}
	}

	private static void validateOutboxMessageRepository(OutboxMessageRepository outboxMessageRepository) {
		if (outboxMessageRepository == null) {
			throw new ApplicationException("outboxMessageRepository is required");
		}
	}

	private static void validateOutboxMessageMapper(OutboxMessageMapper outboxMessageMapper) {
		if (outboxMessageMapper == null) {
			throw new ApplicationException("outboxMessageMapper is required");
		}
	}

	private static void validateClock(Clock clock) {
		if (clock == null) {
			throw new ApplicationException("clock is required");
		}
	}

	private static void validateCommand(CreateOrderCommand command) {
		if (command == null) {
			throw new ApplicationException("command is required");
		}
	}

	private static void validateOutboxMessages(List<OutboxMessage> outboxMessages) {
		if (outboxMessages == null || outboxMessages.isEmpty()) {
			throw new ApplicationException("inventory reservation outbox message is required");
		}
	}
}
