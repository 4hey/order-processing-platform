package io.github._hey.order_processing_platform.ordering.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.command.InvalidInventoryReservationResult;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationFailed;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationSucceeded;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.inbox.ProcessedMessage;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageMapper;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.ProcessedMessageRepository;
import io.github._hey.order_processing_platform.ordering.domain.event.DomainEvent;
import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

@Service
public class HandleInventoryReservationResultService {

	public static final String CONSUMER_NAME = "ordering.inventory-reservation-result-handler";

	private final ProcessedMessageRepository processedMessageRepository;
	private final OrderRepository orderRepository;
	private final OutboxMessageRepository outboxMessageRepository;
	private final OutboxMessageMapper outboxMessageMapper;
	private final OrderInspectionRepository orderInspectionRepository;
	private final OrderInspectionIdGenerator orderInspectionIdGenerator;
	private final Clock clock;

	public HandleInventoryReservationResultService(
			ProcessedMessageRepository processedMessageRepository,
			OrderRepository orderRepository,
			OutboxMessageRepository outboxMessageRepository,
			OutboxMessageMapper outboxMessageMapper,
			OrderInspectionRepository orderInspectionRepository,
			OrderInspectionIdGenerator orderInspectionIdGenerator,
			Clock clock
	) {
		validateProcessedMessageRepository(processedMessageRepository);
		validateOrderRepository(orderRepository);
		validateOutboxMessageRepository(outboxMessageRepository);
		validateOutboxMessageMapper(outboxMessageMapper);
		validateOrderInspectionRepository(orderInspectionRepository);
		validateOrderInspectionIdGenerator(orderInspectionIdGenerator);
		validateClock(clock);

		this.processedMessageRepository = processedMessageRepository;
		this.orderRepository = orderRepository;
		this.outboxMessageRepository = outboxMessageRepository;
		this.outboxMessageMapper = outboxMessageMapper;
		this.orderInspectionRepository = orderInspectionRepository;
		this.orderInspectionIdGenerator = orderInspectionIdGenerator;
		this.clock = clock;
	}

	@Transactional
	public void handle(InventoryReservationResultCommand command) {
		validateCommand(command);

		if (processedMessageRepository.exists(command.messageId(), CONSUMER_NAME)) {
			return;
		}

		if (command instanceof InvalidInventoryReservationResult invalidCommand) {
			recordInvalidMessage(invalidCommand);
			saveProcessedMessage(invalidCommand);
			return;
		}

		OrderId orderId = OrderId.of(command.orderId());
		Order order = orderRepository.findById(orderId)
				.orElse(null);
		if (order == null) {
			recordInvalidMessage(
					command,
					command.orderId(),
					null,
					"order not found for inventory reservation result"
			);
			saveProcessedMessage(command);
			return;
		}

		try {
			applyResult(order, command);
		} catch (DomainException exception) {
			recordConflictingMessage(command, order, exception.getMessage());
			saveProcessedMessage(command);
			return;
		}

		orderRepository.save(order);
		List<DomainEvent> domainEvents = order.pullDomainEvents();
		List<OutboxMessage> outboxMessages = outboxMessageMapper.toOutboxMessages(domainEvents, Instant.now(clock));
		outboxMessageRepository.saveAll(outboxMessages);
		saveProcessedMessage(command);
	}

	private void applyResult(Order order, InventoryReservationResultCommand command) {
		switch (command) {
			case InventoryReservationSucceeded succeeded -> order.markItemsReserved(succeeded.occurredAt());
			case InventoryReservationFailed failed -> order.cancelDueToInventoryShortage(failed.occurredAt());
			case InvalidInventoryReservationResult ignored ->
					throw new ApplicationException("invalid inventory reservation result cannot be applied");
		}
	}

	private void recordInvalidMessage(InvalidInventoryReservationResult command) {
		recordInvalidMessage(command, command.orderId(), null, command.issueReason());
	}

	private void recordInvalidMessage(
			InventoryReservationResultCommand command,
			String orderId,
			String orderStatus,
			String issueReason
	) {
		orderInspectionRepository.save(OrderInspectionView.invalidMessage(
				orderInspectionIdGenerator.generate(),
				orderId,
				orderStatus,
				command.messageType(),
				command.messageId(),
				CONSUMER_NAME,
				issueReason,
				Instant.now(clock)
		));
	}

	private void recordConflictingMessage(
			InventoryReservationResultCommand command,
			Order order,
			String issueReason
	) {
		orderInspectionRepository.save(OrderInspectionView.conflictingMessage(
				orderInspectionIdGenerator.generate(),
				order.orderId().value(),
				order.status().name(),
				command.messageType(),
				command.messageId(),
				CONSUMER_NAME,
				issueReason,
				Instant.now(clock)
		));
	}

	private void saveProcessedMessage(InventoryReservationResultCommand command) {
		processedMessageRepository.save(ProcessedMessage.processed(
				command.messageId(),
				CONSUMER_NAME,
				command.messageType(),
				aggregateId(command),
				Instant.now(clock)
		));
	}

	private static String aggregateId(InventoryReservationResultCommand command) {
		String orderId = command.orderId();
		if (orderId == null || orderId.isBlank()) {
			return null;
		}
		return orderId;
	}

	private static void validateProcessedMessageRepository(ProcessedMessageRepository repository) {
		if (repository == null) {
			throw new ApplicationException("processedMessageRepository is required");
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

	private static void validateOrderInspectionRepository(OrderInspectionRepository orderInspectionRepository) {
		if (orderInspectionRepository == null) {
			throw new ApplicationException("orderInspectionRepository is required");
		}
	}

	private static void validateOrderInspectionIdGenerator(OrderInspectionIdGenerator orderInspectionIdGenerator) {
		if (orderInspectionIdGenerator == null) {
			throw new ApplicationException("orderInspectionIdGenerator is required");
		}
	}

	private static void validateClock(Clock clock) {
		if (clock == null) {
			throw new ApplicationException("clock is required");
		}
	}

	private static void validateCommand(InventoryReservationResultCommand command) {
		if (command == null) {
			throw new ApplicationException("command is required");
		}
	}
}
