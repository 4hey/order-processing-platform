package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataProcessedMessageJpaRepository
		extends JpaRepository<ProcessedMessageEntity, ProcessedMessageEntityId> {

	boolean existsByMessageIdAndConsumerName(String messageId, String consumerName);
}
