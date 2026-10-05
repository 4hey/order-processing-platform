package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.List;
import java.util.Objects;

import org.springframework.data.domain.PageRequest;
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
		repository.findById(inspectionView.id())
				.ifPresentOrElse(
						entity -> entity.updateFrom(inspectionView),
						() -> repository.save(OrderInspectionViewEntity.from(inspectionView))
				);
	}

	@Override
	public boolean existsUnresolvedIssue(IssueType issueType, String issueKey) {
		return repository.existsByIssueTypeAndIssueKeyAndResolvedFalse(issueType.name(), issueKey);
	}

	@Override
	public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
		return repository.findResolvableStuckOrders(PageRequest.of(0, limit))
				.stream()
				.map(OrderInspectionViewEntity::toInspectionView)
				.toList();
	}
}
