package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.inbox.ProcessedMessage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "processed_messages")
@IdClass(ProcessedMessageEntityId.class)
class ProcessedMessageEntity {

	@Id
	@Column(name = "message_id", length = 100)
	private String messageId;

	@Id
	@Column(name = "consumer_name", length = 100)
	private String consumerName;

	@Column(name = "message_type", nullable = false, length = 100)
	private String messageType;

	@Column(name = "aggregate_id", length = 100)
	private String aggregateId;

	@Column(name = "processed_at", nullable = false)
	private Instant processedAt;

	protected ProcessedMessageEntity() {
	}

	private ProcessedMessageEntity(ProcessedMessage processedMessage) {
		this.messageId = processedMessage.messageId();
		this.consumerName = processedMessage.consumerName();
		this.messageType = processedMessage.messageType();
		this.aggregateId = processedMessage.aggregateId();
		this.processedAt = processedMessage.processedAt();
	}

	static ProcessedMessageEntity from(ProcessedMessage processedMessage) {
		return new ProcessedMessageEntity(processedMessage);
	}
}
