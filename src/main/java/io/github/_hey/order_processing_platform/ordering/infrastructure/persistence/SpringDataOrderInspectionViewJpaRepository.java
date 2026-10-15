package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataOrderInspectionViewJpaRepository extends JpaRepository<OrderInspectionViewEntity, String> {

	boolean existsByIssueTypeAndIssueKeyAndResolvedFalse(String issueType, String issueKey);

	@Query(value = """
			SELECT i.*
			FROM order_inspection_views i
			WHERE i.issue_type = 'STUCK_ORDER'
			  AND i.resolved = false
			  AND EXISTS (
			      SELECT 1
			      FROM orders o
			      WHERE o.order_id = i.order_id
			        AND o.status <> i.order_status
			  )
			ORDER BY i.detected_at ASC
			LIMIT :limit
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<OrderInspectionViewEntity> findResolvableStuckOrders(@Param("limit") int limit);
}
