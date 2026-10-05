package io.github._hey.order_processing_platform.ordering.application.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;

class StuckOrderResolutionProcessorTest {

	private static final Instant DETECTED_AT = Instant.parse("2026-07-27T09:00:00Z");
	private static final Instant RESOLVED_AT = Instant.parse("2026-07-27T10:00:00Z");

	@Test
	void resolvesResolvableStuckOrdersFromRepository() {
		CapturingOrderInspectionRepository repository = new CapturingOrderInspectionRepository(List.of(
				stuckOrder("inspection-001"),
				stuckOrder("inspection-002")
		));
		StuckOrderResolutionProcessor processor = new StuckOrderResolutionProcessor(repository, 20);

		processor.resolveResolvableStuckOrders(RESOLVED_AT);

		assertThat(repository.limit).isEqualTo(20);
		assertThat(repository.savedViews)
				.extracting(OrderInspectionView::id)
				.containsExactly("inspection-001", "inspection-002");
		assertThat(repository.savedViews)
				.allSatisfy(view -> {
					assertThat(view.resolved()).isTrue();
					assertThat(view.resolvedAt()).isEqualTo(RESOLVED_AT);
				});
	}

	@Test
	void rejectsNullOrderInspectionRepository() {
		assertThatThrownBy(() -> new StuckOrderResolutionProcessor(null, 1))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderInspectionRepository is required");
	}

	@Test
	void rejectsInvalidResolutionBatchSize() {
		assertThatThrownBy(() -> new StuckOrderResolutionProcessor(new CapturingOrderInspectionRepository(List.of()), 0))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("resolutionBatchSize must be greater than or equal to 1");
	}

	private static OrderInspectionView stuckOrder(String id) {
		return OrderInspectionView.reconstruct(
				id,
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER,
				"order-001:AWAITING_PAYMENT_CONFIRMATION",
				"order stayed in an intermediate status longer than the configured threshold",
				null,
				null,
				null,
				null,
				null,
				null,
				DETECTED_AT,
				"Check OutboxMessage, RabbitMQ queue, and result consumer status",
				false,
				null
		);
	}

	private static class CapturingOrderInspectionRepository implements OrderInspectionRepository {

		private final List<OrderInspectionView> resolvableViews;
		private final List<OrderInspectionView> savedViews = new ArrayList<>();
		private Integer limit;

		private CapturingOrderInspectionRepository(List<OrderInspectionView> resolvableViews) {
			this.resolvableViews = resolvableViews;
		}

		@Override
		public void save(OrderInspectionView inspectionView) {
			savedViews.add(inspectionView);
		}

		@Override
		public boolean existsUnresolvedIssue(IssueType issueType, String issueKey) {
			return false;
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			this.limit = limit;
			return resolvableViews;
		}
	}
}
