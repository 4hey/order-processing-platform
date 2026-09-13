package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataOrderInspectionViewJpaRepository extends JpaRepository<OrderInspectionViewEntity, String> {

	boolean existsByIssueTypeAndIssueKeyAndResolvedFalse(String issueType, String issueKey);
}
