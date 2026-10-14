package io.github._hey.order_processing_platform.ordering.application.port;

import java.time.Instant;
import java.util.List;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;

public interface OutboxMessageRepository {

	void saveAll(List<OutboxMessage> messages);

	List<OutboxMessage> findPendingMessages(int limit);

	List<OutboxMessage> findStaleProcessingMessages(Instant threshold, int limit);

	void save(OutboxMessage message);

	boolean saveIfProcessingTokenMatches(OutboxMessage message, String expectedProcessingToken);
}
