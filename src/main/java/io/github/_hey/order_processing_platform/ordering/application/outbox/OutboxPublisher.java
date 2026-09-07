package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

@Component
public class OutboxPublisher {

	private final OutboxMessageRepository outboxMessageRepository;
	private final OutboxMessagePublishProcessor processor;
	private final int batchSize;

	public OutboxPublisher(
			OutboxMessageRepository outboxMessageRepository,
			OutboxMessagePublishProcessor processor,
			@Value("${ordering.outbox-publisher.batch-size:100}") int batchSize
	) {
		validateOutboxMessageRepository(outboxMessageRepository);
		validateProcessor(processor);
		validateBatchSize(batchSize);

		this.outboxMessageRepository = outboxMessageRepository;
		this.processor = processor;
		this.batchSize = batchSize;
	}

	public void publishPendingMessages() {
		List<OutboxMessage> messages = outboxMessageRepository.findPendingMessages(batchSize);
		List<String> failedMessageIds = new ArrayList<>();
		RuntimeException firstFailure = null;

		for (OutboxMessage message : messages) {
			try {
				processor.publishOne(message);
			} catch (RuntimeException exception) {
				failedMessageIds.add(message.id());
				if (firstFailure == null) {
					firstFailure = exception;
				}
			}
		}

		if (!failedMessageIds.isEmpty()) {
			throw new ApplicationException("failed to process outbox messages: " + failedMessageIds, firstFailure);
		}
	}

	private static void validateOutboxMessageRepository(OutboxMessageRepository outboxMessageRepository) {
		if (outboxMessageRepository == null) {
			throw new ApplicationException("outboxMessageRepository is required");
		}
	}

	private static void validateProcessor(OutboxMessagePublishProcessor processor) {
		if (processor == null) {
			throw new ApplicationException("processor is required");
		}
	}

	private static void validateBatchSize(int batchSize) {
		if (batchSize < 1) {
			throw new ApplicationException("batchSize must be greater than or equal to 1");
		}
	}
}
