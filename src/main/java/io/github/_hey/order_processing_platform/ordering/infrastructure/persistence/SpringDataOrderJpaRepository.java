package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataOrderJpaRepository extends JpaRepository<OrderEntity, String> {

	@Query("""
			SELECT o
			FROM OrderEntity o
			WHERE o.status IN :statuses
			  AND o.statusChangedAt < :cutoff
			  AND NOT EXISTS (
			      SELECT 1
			      FROM OrderInspectionViewEntity i
			      WHERE i.orderId = o.orderId
			        AND i.orderStatus = o.status
			        AND i.issueType = 'STUCK_ORDER'
			        AND i.resolved = false
			  )
			ORDER BY o.statusChangedAt ASC
			""")
	List<OrderEntity> findStuckOrderCandidates(
			@Param("statuses") Collection<String> statuses,
			@Param("cutoff") Instant cutoff,
			Pageable pageable
	);
}
