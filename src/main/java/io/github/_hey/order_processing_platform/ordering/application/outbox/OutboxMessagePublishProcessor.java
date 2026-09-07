package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.time.Clock;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

@Component
public class OutboxMessagePublishProcessor {

	private final OutboxMessageRepository outboxMessageRepository;
	private final OutboxMessagePublisher outboxMessagePublisher;
	private final Clock clock;
	private final int maxPublishFailureCount;

	public OutboxMessagePublishProcessor(
			OutboxMessageRepository outboxMessageRepository,
			OutboxMessagePublisher outboxMessagePublisher,
			Clock clock,
			@Value("${ordering.outbox-publisher.max-publish-failure-count:3}") int maxPublishFailureCount
	) {
		validateOutboxMessageRepository(outboxMessageRepository);
		validateOutboxMessagePublisher(outboxMessagePublisher);
		validateClock(clock);
		validateMaxPublishFailureCount(maxPublishFailureCount);

		this.outboxMessageRepository = outboxMessageRepository;
		this.outboxMessagePublisher = outboxMessagePublisher;
		this.clock = clock;
		this.maxPublishFailureCount = maxPublishFailureCount;
	}

	@Transactional
	public void publishOne(OutboxMessage message) {
		try {
			outboxMessagePublisher.publish(message);
			message.markPublished(Instant.now(clock));
		} catch (RuntimeException exception) {
			message.recordPublishFailure(errorMessage(exception));
			if (message.publishFailureCount() >= maxPublishFailureCount) {
				message.markFailed();
			}
		}
		outboxMessageRepository.save(message);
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
}
