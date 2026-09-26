package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.Objects;

import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.inbox.ProcessedMessage;
import io.github._hey.order_processing_platform.ordering.application.port.ProcessedMessageRepository;

@Repository
public class JpaProcessedMessageRepository implements ProcessedMessageRepository {

	private final SpringDataProcessedMessageJpaRepository repository;

	public JpaProcessedMessageRepository(SpringDataProcessedMessageJpaRepository repository) {
		this.repository = Objects.requireNonNull(repository, "repository is required");
	}

	@Override
	public boolean exists(String messageId, String consumerName) {
		return repository.existsByMessageIdAndConsumerName(messageId, consumerName);
	}

	@Override
	public void save(ProcessedMessage processedMessage) {
		repository.save(ProcessedMessageEntity.from(processedMessage));
	}
}
