package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;

class ProcessedMessageEntityId implements Serializable {

	private String messageId;
	private String consumerName;

	protected ProcessedMessageEntityId() {
	}

	ProcessedMessageEntityId(String messageId, String consumerName) {
		this.messageId = messageId;
		this.consumerName = consumerName;
	}

	@Override
	public boolean equals(Object object) {
		if (this == object) {
			return true;
		}
		if (!(object instanceof ProcessedMessageEntityId that)) {
			return false;
		}
		return Objects.equals(messageId, that.messageId)
				&& Objects.equals(consumerName, that.consumerName);
	}

	@Override
	public int hashCode() {
		return Objects.hash(messageId, consumerName);
	}
}
