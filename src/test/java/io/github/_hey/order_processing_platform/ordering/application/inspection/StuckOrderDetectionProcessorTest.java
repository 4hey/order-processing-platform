package io.github._hey.order_processing_platform.ordering.application.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.CancellationReason;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;

class StuckOrderDetectionProcessorTest {

	private static final Instant CUTOFF = Instant.parse("2026-07-27T09:30:00Z");
	private static final Instant DETECTED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CREATED_AT = Instant.parse("2026-07-27T09:00:00Z");

	@Test
	void recordsNewStuckOrdersFromRepositoryCandidates() {
		CapturingOrderRepository orderRepository = new CapturingOrderRepository(List.of(
				order("order-001", OrderStatus.AWAITING_INVENTORY_RESERVATION),
				order("order-002", OrderStatus.AWAITING_PAYMENT_CONFIRMATION)
		));
		CapturingOrderInspectionRepository orderInspectionRepository = new CapturingOrderInspectionRepository();
		StuckOrderDetectionProcessor processor = new StuckOrderDetectionProcessor(
				orderRepository,
				orderInspectionRepository,
				new IncrementingOrderInspectionIdGenerator(),
				20
		);

		processor.recordNewStuckOrders(CUTOFF, DETECTED_AT);

		assertThat(orderRepository.statuses)
				.containsExactlyInAnyOrder(
						OrderStatus.AWAITING_INVENTORY_RESERVATION,
						OrderStatus.AWAITING_PAYMENT_CONFIRMATION
				);
		assertThat(orderRepository.cutoff).isEqualTo(CUTOFF);
		assertThat(orderRepository.limit).isEqualTo(20);
		assertThat(orderInspectionRepository.savedViews)
				.extracting(OrderInspectionView::id)
				.containsExactly("inspection-001", "inspection-002");
		assertThat(orderInspectionRepository.savedViews)
				.extracting(OrderInspectionView::orderId)
				.containsExactly("order-001", "order-002");
		assertThat(orderInspectionRepository.savedViews)
				.extracting(OrderInspectionView::issueType)
				.containsExactly(IssueType.STUCK_ORDER, IssueType.STUCK_ORDER);
		assertThat(orderInspectionRepository.savedViews)
				.extracting(OrderInspectionView::detectedAt)
				.containsExactly(DETECTED_AT, DETECTED_AT);
	}

	@Test
	void rejectsNullOrderRepository() {
		assertThatThrownBy(() -> new StuckOrderDetectionProcessor(
				null,
				new CapturingOrderInspectionRepository(),
				new IncrementingOrderInspectionIdGenerator(),
				1
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderRepository is required");
	}

	@Test
	void rejectsNullOrderInspectionRepository() {
		assertThatThrownBy(() -> new StuckOrderDetectionProcessor(
				new CapturingOrderRepository(List.of()),
				null,
				new IncrementingOrderInspectionIdGenerator(),
				1
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderInspectionRepository is required");
	}

	@Test
	void rejectsNullOrderInspectionIdGenerator() {
		assertThatThrownBy(() -> new StuckOrderDetectionProcessor(
				new CapturingOrderRepository(List.of()),
				new CapturingOrderInspectionRepository(),
				null,
				1
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderInspectionIdGenerator is required");
	}

	@Test
	void rejectsInvalidDetectionBatchSize() {
		assertThatThrownBy(() -> new StuckOrderDetectionProcessor(
				new CapturingOrderRepository(List.of()),
				new CapturingOrderInspectionRepository(),
				new IncrementingOrderInspectionIdGenerator(),
				0
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("detectionBatchSize must be greater than or equal to 1");
	}

	private static Order order(String orderId, OrderStatus status) {
		return Order.reconstruct(
				OrderId.of(orderId),
				CustomerId.of("customer-001"),
				PaymentMethodId.of("payment-method-001"),
				List.of(OrderLine.of(ProductId.of("product-001"), Quantity.of(1))),
				status,
				cancellationReason(status),
				CREATED_AT,
				CUTOFF.minusSeconds(1),
				status == OrderStatus.CONFIRMED ? CUTOFF.minusSeconds(1) : null,
				status == OrderStatus.CANCELLED ? CUTOFF.minusSeconds(1) : null
		);
	}

	private static CancellationReason cancellationReason(OrderStatus status) {
		return status == OrderStatus.CANCELLED ? CancellationReason.INVENTORY_SHORTAGE : null;
	}

	private static class CapturingOrderRepository implements OrderRepository {

		private final List<Order> candidates;
		private Collection<OrderStatus> statuses;
		private Instant cutoff;
		private Integer limit;

		private CapturingOrderRepository(List<Order> candidates) {
			this.candidates = candidates;
		}

		@Override
		public Optional<Order> findById(OrderId orderId) {
			return Optional.empty();
		}

		@Override
		public List<Order> findStuckOrderCandidates(Collection<OrderStatus> statuses, Instant cutoff, int limit) {
			this.statuses = List.copyOf(statuses);
			this.cutoff = cutoff;
			this.limit = limit;
			return candidates;
		}

		@Override
		public void save(Order order) {
		}
	}

	private static class CapturingOrderInspectionRepository implements OrderInspectionRepository {

		private final List<OrderInspectionView> savedViews = new ArrayList<>();

		@Override
		public void save(OrderInspectionView inspectionView) {
			savedViews.add(inspectionView);
		}

		@Override
		public boolean existsUnresolvedIssue(OrderInspectionView inspectionView) {
			return false;
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return List.of();
		}
	}

	private static class IncrementingOrderInspectionIdGenerator implements OrderInspectionIdGenerator {

		private int count;

		@Override
		public String generate() {
			count++;
			return "inspection-%03d".formatted(count);
		}
	}
}
