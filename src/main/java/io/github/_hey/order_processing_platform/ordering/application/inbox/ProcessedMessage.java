package io.github._hey.order_processing_platform.ordering.application.inbox;

import java.time.Instant;
import java.util.Objects;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public class ProcessedMessage {

	private final String messageId;
	private final String consumerName;
	private final String messageType;
	private final String aggregateId;
	private final Instant processedAt;

	private ProcessedMessage(
			String messageId,
			String consumerName,
			String messageType,
			String aggregateId,
			Instant processedAt
	) {
		validateRequired(messageId, "messageId");
		validateRequired(consumerName, "consumerName");
		validateRequired(messageType, "messageType");
		validateProcessedAt(processedAt);

		this.messageId = messageId;
		this.consumerName = consumerName;
		this.messageType = messageType;
		this.aggregateId = aggregateId;
		this.processedAt = processedAt;
	}

	public static ProcessedMessage processed(
			String messageId,
			String consumerName,
			String messageType,
			String aggregateId,
			Instant processedAt
	) {
		return new ProcessedMessage(messageId, consumerName, messageType, aggregateId, processedAt);
	}

	public String messageId() {
		return messageId;
	}

	public String consumerName() {
		return consumerName;
	}

	public String messageType() {
		return messageType;
	}

	public String aggregateId() {
		return aggregateId;
	}

	public Instant processedAt() {
		return processedAt;
	}

	@Override
	public boolean equals(Object object) {
		if (this == object) {
			return true;
		}
		if (!(object instanceof ProcessedMessage that)) {
			return false;
		}
		return Objects.equals(messageId, that.messageId)
				&& Objects.equals(consumerName, that.consumerName);
	}

	@Override
	public int hashCode() {
		return Objects.hash(messageId, consumerName);
	}

	private static void validateRequired(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new ApplicationException(name + " is required");
		}
	}

	private static void validateProcessedAt(Instant processedAt) {
		if (processedAt == null) {
			throw new ApplicationException("processedAt is required");
		}
	}
}
