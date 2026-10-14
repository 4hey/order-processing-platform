package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxProcessingTokenGenerator;

public class OutboxMessageProcessingStartProcessor {

	private final OutboxMessageRepository outboxMessageRepository;
	private final OutboxProcessingTokenGenerator processingTokenGenerator;
	private final Clock clock;
	private final int batchSize;

	public OutboxMessageProcessingStartProcessor(
			OutboxMessageRepository outboxMessageRepository,
			OutboxProcessingTokenGenerator processingTokenGenerator,
			Clock clock,
			int batchSize
	) {
		validateOutboxMessageRepository(outboxMessageRepository);
		validateProcessingTokenGenerator(processingTokenGenerator);
		validateClock(clock);
		validateBatchSize(batchSize);

		this.outboxMessageRepository = outboxMessageRepository;
		this.processingTokenGenerator = processingTokenGenerator;
		this.clock = clock;
		this.batchSize = batchSize;
	}

	@Transactional
	public List<OutboxMessage> start() {
		Instant now = Instant.now(clock);
		List<OutboxMessage> messages = outboxMessageRepository.findPendingMessages(batchSize);
		messages.forEach(message -> message.startProcessing(now, processingTokenGenerator.generate()));
		outboxMessageRepository.saveAll(messages);

		return messages;
	}

	private static void validateOutboxMessageRepository(OutboxMessageRepository outboxMessageRepository) {
		if (outboxMessageRepository == null) {
			throw new ApplicationException("outboxMessageRepository is required");
		}
	}

	private static void validateProcessingTokenGenerator(OutboxProcessingTokenGenerator processingTokenGenerator) {
		if (processingTokenGenerator == null) {
			throw new ApplicationException("processingTokenGenerator is required");
		}
	}

	private static void validateBatchSize(int batchSize) {
		if (batchSize < 1) {
			throw new ApplicationException("batchSize must be greater than or equal to 1");
		}
	}

	private static void validateClock(Clock clock) {
		if (clock == null) {
			throw new ApplicationException("clock is required");
		}
	}
}
