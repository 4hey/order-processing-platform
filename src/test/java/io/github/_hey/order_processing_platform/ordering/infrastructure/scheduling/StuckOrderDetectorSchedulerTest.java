package io.github._hey.order_processing_platform.ordering.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderDetectionProcessor;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderDetector;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderResolutionProcessor;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;

class StuckOrderDetectorSchedulerTest {

	@Test
	void delegatesDetectionToStuckOrderDetector() {
		CapturingStuckOrderDetector detector = new CapturingStuckOrderDetector();
		StuckOrderDetectorScheduler scheduler = new StuckOrderDetectorScheduler(detector);

		scheduler.detectStuckOrders();

		assertThat(detector.detectCount).isEqualTo(1);
	}

	@Test
	void schedulesDetectionWithConfiguredFixedDelay() throws Exception {
		Method method = StuckOrderDetectorScheduler.class.getDeclaredMethod("detectStuckOrders");

		Scheduled scheduled = method.getAnnotation(Scheduled.class);

		assertThat(scheduled.fixedDelayString()).isEqualTo("${ordering.stuck-order-detector.fixed-delay-ms:60000}");
	}

	@Test
	void usesConditionalSchedulingProperty() {
		ConditionalOnProperty conditional = StuckOrderDetectorScheduler.class.getAnnotation(
				ConditionalOnProperty.class
		);

		assertThat(conditional.name()).containsExactly("ordering.stuck-order-detector.scheduling.enabled");
		assertThat(conditional.havingValue()).isEqualTo("true");
		assertThat(conditional.matchIfMissing()).isTrue();
	}

	@Test
	void rejectsNullStuckOrderDetector() {
		assertThatThrownBy(() -> new StuckOrderDetectorScheduler(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("stuckOrderDetector is required");
	}

	private static class CapturingStuckOrderDetector extends StuckOrderDetector {

		private int detectCount;

		private CapturingStuckOrderDetector() {
			super(
					Clock.systemUTC(),
					Duration.ofMinutes(30),
					new StuckOrderResolutionProcessor(new NoopOrderInspectionRepository(), 1),
					new StuckOrderDetectionProcessor(
							new NoopOrderRepository(),
							new NoopOrderInspectionRepository(),
							() -> "inspection-001",
							1
					)
			);
		}

		@Override
		public void detect() {
			detectCount++;
		}
	}

	private static class NoopOrderRepository implements OrderRepository {

		@Override
		public Optional<Order> findById(OrderId orderId) {
			return Optional.empty();
		}

		@Override
		public List<Order> findStuckOrderCandidates(java.util.Collection<OrderStatus> statuses, Instant cutoff, int limit) {
			return List.of();
		}

		@Override
		public void save(Order order) {
		}
	}

	private static class NoopOrderInspectionRepository implements OrderInspectionRepository {

		@Override
		public void save(OrderInspectionView inspectionView) {
		}

		@Override
		public boolean existsUnresolvedIssue(IssueType issueType, String issueKey) {
			return false;
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return List.of();
		}
	}
}
