package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataOrderJpaRepository extends JpaRepository<OrderEntity, String> {

	@Query(value = """
			SELECT o.*
			FROM orders o
			WHERE o.status IN (:statuses)
			  AND o.status_changed_at < :cutoff
			  AND NOT EXISTS (
			      SELECT 1
			      FROM order_inspection_views i
			      WHERE i.order_id = o.order_id
			        AND i.order_status = o.status
			        AND i.issue_type = 'STUCK_ORDER'
			        AND i.resolved = false
			  )
			ORDER BY o.status_changed_at ASC
			LIMIT :limit
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<OrderEntity> findStuckOrderCandidates(
			@Param("statuses") Collection<String> statuses,
			@Param("cutoff") Instant cutoff,
			@Param("limit") int limit
	);
}
