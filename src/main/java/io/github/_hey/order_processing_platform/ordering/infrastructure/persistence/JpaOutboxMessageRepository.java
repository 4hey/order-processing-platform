package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageStatus;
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

	@Override
	public List<OutboxMessage> findPendingMessages(int limit) {
		return repository.findByStatusOrderByCreatedAtAsc(
						OutboxMessageStatus.PENDING.name(),
						PageRequest.of(0, limit)
				).stream()
				.map(OutboxMessageEntity::toMessage)
				.toList();
	}

	@Override
	public void save(OutboxMessage message) {
		repository.findById(message.id())
				.ifPresentOrElse(
						entity -> entity.updateFrom(message),
						() -> repository.save(OutboxMessageEntity.from(message))
				);
	}
}
