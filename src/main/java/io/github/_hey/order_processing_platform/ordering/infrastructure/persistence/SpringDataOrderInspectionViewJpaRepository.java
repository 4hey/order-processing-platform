package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface SpringDataOrderInspectionViewJpaRepository extends JpaRepository<OrderInspectionViewEntity, String> {

	boolean existsByIssueTypeAndIssueKeyAndResolvedFalse(String issueType, String issueKey);

	@Query("""
			SELECT i
			FROM OrderInspectionViewEntity i
			WHERE i.issueType = 'STUCK_ORDER'
			  AND i.resolved = false
			  AND EXISTS (
			      SELECT 1
			      FROM OrderEntity o
			      WHERE o.orderId = i.orderId
			        AND o.status <> i.orderStatus
			  )
			ORDER BY i.detectedAt ASC
			""")
	List<OrderInspectionViewEntity> findResolvableStuckOrders(Pageable pageable);
}
