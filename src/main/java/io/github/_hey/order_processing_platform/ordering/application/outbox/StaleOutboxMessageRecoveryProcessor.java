package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

public class StaleOutboxMessageRecoveryProcessor {

	private final OutboxMessageRepository outboxMessageRepository;
	private final Clock clock;
	private final Duration processingTimeout;
	private final int batchSize;

	public StaleOutboxMessageRecoveryProcessor(
			OutboxMessageRepository outboxMessageRepository,
			Clock clock,
			Duration processingTimeout,
			int batchSize
	) {
		validateOutboxMessageRepository(outboxMessageRepository);
		validateClock(clock);
		validateProcessingTimeout(processingTimeout);
		validateBatchSize(batchSize);

		this.outboxMessageRepository = outboxMessageRepository;
		this.clock = clock;
		this.processingTimeout = processingTimeout;
		this.batchSize = batchSize;
	}

	@Transactional
	public void recover() {
		Instant threshold = Instant.now(clock).minus(processingTimeout);
		List<OutboxMessage> messages = outboxMessageRepository.findStaleProcessingMessages(threshold, batchSize);
		messages.forEach(OutboxMessage::returnToPending);
		outboxMessageRepository.saveAll(messages);
	}

	private static void validateOutboxMessageRepository(OutboxMessageRepository outboxMessageRepository) {
		if (outboxMessageRepository == null) {
			throw new ApplicationException("outboxMessageRepository is required");
		}
	}

	private static void validateClock(Clock clock) {
		if (clock == null) {
			throw new ApplicationException("clock is required");
		}
	}

	private static void validateProcessingTimeout(Duration processingTimeout) {
		if (processingTimeout == null) {
			throw new ApplicationException("processingTimeout is required");
		}
		if (processingTimeout.isNegative() || processingTimeout.isZero()) {
			throw new ApplicationException("processingTimeout must be positive");
		}
	}

	private static void validateBatchSize(int batchSize) {
		if (batchSize < 1) {
			throw new ApplicationException("batchSize must be greater than or equal to 1");
		}
	}
}
