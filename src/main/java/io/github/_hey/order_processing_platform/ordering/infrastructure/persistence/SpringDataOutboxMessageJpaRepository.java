	package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

	import java.util.List;

	import org.springframework.data.domain.Pageable;
	import org.springframework.data.jpa.repository.JpaRepository;

	interface SpringDataOutboxMessageJpaRepository extends JpaRepository<OutboxMessageEntity, String> {

		List<OutboxMessageEntity> findByStatusOrderByCreatedAtAsc(String status, Pageable pageable);
	}
