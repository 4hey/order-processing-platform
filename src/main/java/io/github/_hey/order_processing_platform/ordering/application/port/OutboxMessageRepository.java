package io.github._hey.order_processing_platform.ordering.application.port;

import java.util.List;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;

public interface OutboxMessageRepository {

	void saveAll(List<OutboxMessage> messages);

	List<OutboxMessage> findPendingMessages(int limit);

	void save(OutboxMessage message);
}
