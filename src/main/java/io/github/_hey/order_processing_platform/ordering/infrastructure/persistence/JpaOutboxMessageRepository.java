package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.List;

import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

@Repository
public class JpaOutboxMessageRepository implements OutboxMessageRepository {

	private final SpringDataOutboxMessageJpaRepository repository;

	public JpaOutboxMessageRepository(SpringDataOutboxMessageJpaRepository repository) {
		this.repository = repository;
	}

	@Override
	public void saveAll(List<OutboxMessage> messages) {
		repository.saveAll(messages.stream()
				.map(OutboxMessageEntity::from)
				.toList());
	}
}
