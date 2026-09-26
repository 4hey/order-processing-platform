package io.github._hey.order_processing_platform.ordering.application.port;

import io.github._hey.order_processing_platform.ordering.application.inbox.ProcessedMessage;

public interface ProcessedMessageRepository {

	boolean exists(String messageId, String consumerName);

	void save(ProcessedMessage processedMessage);
}
