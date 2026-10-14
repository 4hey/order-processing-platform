package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataOutboxMessageJpaRepository extends JpaRepository<OutboxMessageEntity, String> {

	@Query(value = """
			SELECT *
			FROM outbox_messages
			WHERE status = 'PENDING'
			ORDER BY created_at
			LIMIT :limit
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<OutboxMessageEntity> findPendingMessages(
			@Param("limit") int limit
	);

	@Query(value = """
			SELECT *
			FROM outbox_messages
			WHERE status = 'PROCESSING'
			  AND processing_started_at < :threshold
			ORDER BY processing_started_at
			LIMIT :limit
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<OutboxMessageEntity> findStaleProcessingMessages(
			@Param("threshold") Instant threshold,
			@Param("limit") int limit
	);

	@Modifying
	@Query(value = """
			UPDATE outbox_messages
			SET status = :status,
			    processing_started_at = :processingStartedAt,
			    processing_token = :processingToken,
			    published_at = :publishedAt,
			    publish_failure_count = :publishFailureCount,
			    last_error = :lastError
			WHERE id = :id
			  AND status = 'PROCESSING'
			  AND processing_token = :expectedProcessingToken
			""", nativeQuery = true)
	int updateIfProcessingTokenMatches(
			@Param("id") String id,
			@Param("status") String status,
			@Param("processingStartedAt") Instant processingStartedAt,
			@Param("processingToken") String processingToken,
			@Param("publishedAt") Instant publishedAt,
			@Param("publishFailureCount") int publishFailureCount,
			@Param("lastError") String lastError,
			@Param("expectedProcessingToken") String expectedProcessingToken
	);
}
