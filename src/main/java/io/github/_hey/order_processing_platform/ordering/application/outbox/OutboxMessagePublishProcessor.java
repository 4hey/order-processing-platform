package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.time.Clock;
import java.time.Instant;

import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

public class OutboxMessagePublishProcessor {

	private final OutboxMessageRepository outboxMessageRepository;
	private final OrderInspectionRepository orderInspectionRepository;
	private final OrderInspectionIdGenerator orderInspectionIdGenerator;
	private final OutboxMessagePublisher outboxMessagePublisher;
	private final Clock clock;
	private final int maxPublishFailureCount;

	public OutboxMessagePublishProcessor(
			OutboxMessageRepository outboxMessageRepository,
			OrderInspectionRepository orderInspectionRepository,
			OrderInspectionIdGenerator orderInspectionIdGenerator,
			OutboxMessagePublisher outboxMessagePublisher,
			Clock clock,
			int maxPublishFailureCount
	) {
		validateOutboxMessageRepository(outboxMessageRepository);
		validateOrderInspectionRepository(orderInspectionRepository);
		validateOrderInspectionIdGenerator(orderInspectionIdGenerator);
		validateOutboxMessagePublisher(outboxMessagePublisher);
		validateClock(clock);
		validateMaxPublishFailureCount(maxPublishFailureCount);

		this.outboxMessageRepository = outboxMessageRepository;
		this.orderInspectionRepository = orderInspectionRepository;
		this.orderInspectionIdGenerator = orderInspectionIdGenerator;
		this.outboxMessagePublisher = outboxMessagePublisher;
		this.clock = clock;
		this.maxPublishFailureCount = maxPublishFailureCount;
	}

	@Transactional
	public void publishOne(OutboxMessage message) {
		validateOutboxMessage(message);

		String processingToken = message.processingToken();
		try {
			outboxMessagePublisher.publish(message);
		} catch (RuntimeException exception) {
			message.recordPublishFailure(errorMessage(exception));
			if (message.publishFailureCount() >= maxPublishFailureCount) {
				message.markFailed();
			} else {
				message.returnToPending();
			}
			boolean saved = outboxMessageRepository.saveIfProcessingTokenMatches(message, processingToken);
			if (saved && message.status() == OutboxMessageStatus.FAILED) {
				saveOutboxPublishFailedInspectionView(message);
			}
			return;
		}

		message.markPublished(Instant.now(clock));
		outboxMessageRepository.saveIfProcessingTokenMatches(message, processingToken);
	}

	private void saveOutboxPublishFailedInspectionView(OutboxMessage message) {
		OrderInspectionView inspectionView = OrderInspectionView.outboxPublishFailed(
				orderInspectionIdGenerator.generate(),
				message,
				Instant.now(clock)
		);
		if (!orderInspectionRepository.existsUnresolvedIssue(inspectionView)) {
			orderInspectionRepository.save(inspectionView);
		}
	}

	private static String errorMessage(RuntimeException exception) {
		String message = exception.getMessage();
		if (message == null || message.isBlank()) {
			return exception.getClass().getSimpleName();
		}
		return message;
	}

	private static void validateOutboxMessageRepository(OutboxMessageRepository outboxMessageRepository) {
		if (outboxMessageRepository == null) {
			throw new ApplicationException("outboxMessageRepository is required");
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

	private static void validateOutboxMessagePublisher(OutboxMessagePublisher outboxMessagePublisher) {
		if (outboxMessagePublisher == null) {
			throw new ApplicationException("outboxMessagePublisher is required");
		}
	}

	private static void validateClock(Clock clock) {
		if (clock == null) {
			throw new ApplicationException("clock is required");
		}
	}

	private static void validateMaxPublishFailureCount(int maxPublishFailureCount) {
		if (maxPublishFailureCount < 0) {
			throw new ApplicationException("maxPublishFailureCount must be greater than or equal to 0");
		}
	}

	private static void validateOutboxMessage(OutboxMessage message) {
		if (message == null) {
			throw new ApplicationException("outboxMessage is required");
		}
		if (message.status() != OutboxMessageStatus.PROCESSING) {
			throw new ApplicationException("outboxMessage must be processing");
		}
		if (message.processingToken() == null || message.processingToken().isBlank()) {
			throw new ApplicationException("outboxMessage processingToken is required");
		}
	}
}
