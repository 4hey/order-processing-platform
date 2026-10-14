package io.github._hey.order_processing_platform.ordering.application.outbox;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

@Component
public class OutboxPublisher {

	private final StaleOutboxMessageRecoveryProcessor recoveryProcessor;
	private final OutboxMessageProcessingStartProcessor processingStartProcessor;
	private final OutboxMessagePublishProcessor publishProcessor;

	public OutboxPublisher(
			StaleOutboxMessageRecoveryProcessor recoveryProcessor,
			OutboxMessageProcessingStartProcessor processingStartProcessor,
			OutboxMessagePublishProcessor publishProcessor
	) {
		validateRecoveryProcessor(recoveryProcessor);
		validateProcessingStartProcessor(processingStartProcessor);
		validatePublishProcessor(publishProcessor);

		this.recoveryProcessor = recoveryProcessor;
		this.processingStartProcessor = processingStartProcessor;
		this.publishProcessor = publishProcessor;
	}

	public void publishPendingMessages() {
		recoveryProcessor.recover();
		List<OutboxMessage> messages = processingStartProcessor.start();
		List<String> failedMessageIds = new ArrayList<>();
		RuntimeException firstFailure = null;

		for (OutboxMessage message : messages) {
			try {
				publishProcessor.publishOne(message);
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

	private static void validateRecoveryProcessor(StaleOutboxMessageRecoveryProcessor recoveryProcessor) {
		if (recoveryProcessor == null) {
			throw new ApplicationException("recoveryProcessor is required");
		}
	}

	private static void validateProcessingStartProcessor(OutboxMessageProcessingStartProcessor processingStartProcessor) {
		if (processingStartProcessor == null) {
			throw new ApplicationException("processingStartProcessor is required");
		}
	}

	private static void validatePublishProcessor(OutboxMessagePublishProcessor publishProcessor) {
		if (publishProcessor == null) {
			throw new ApplicationException("publishProcessor is required");
		}
	}
}
