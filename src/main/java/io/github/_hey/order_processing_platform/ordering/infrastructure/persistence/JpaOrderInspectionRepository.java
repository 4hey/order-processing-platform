package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.Objects;

import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;

@Repository
public class JpaOrderInspectionRepository implements OrderInspectionRepository {

	private final SpringDataOrderInspectionViewJpaRepository repository;

	public JpaOrderInspectionRepository(SpringDataOrderInspectionViewJpaRepository repository) {
		this.repository = Objects.requireNonNull(repository, "repository is required");
	}

	@Override
	public void save(OrderInspectionView inspectionView) {
		repository.save(OrderInspectionViewEntity.from(inspectionView));
	}

	@Override
	public boolean existsUnresolvedIssue(IssueType issueType, String issueKey) {
		return repository.existsByIssueTypeAndIssueKeyAndResolvedFalse(issueType.name(), issueKey);
	}
}
