package io.github._hey.order_processing_platform.ordering.application.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;

class StuckOrderDetectorTest {

	private static final Instant NOW = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CUTOFF = Instant.parse("2026-07-27T09:30:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final Duration THRESHOLD = Duration.ofMinutes(30);

	@Test
	void delegatesResolutionThenDetectionToProcessors() {
		List<String> calls = new ArrayList<>();
		CapturingResolutionProcessor resolutionProcessor = new CapturingResolutionProcessor(calls);
		CapturingDetectionProcessor detectionProcessor = new CapturingDetectionProcessor(calls);
		StuckOrderDetector detector = new StuckOrderDetector(
				FIXED_CLOCK,
				THRESHOLD,
				resolutionProcessor,
				detectionProcessor
		);

		detector.detect();

		assertThat(calls).containsExactly("resolution", "detection");
		assertThat(resolutionProcessor.resolvedAt).isEqualTo(NOW);
		assertThat(detectionProcessor.cutoff).isEqualTo(CUTOFF);
		assertThat(detectionProcessor.detectedAt).isEqualTo(NOW);
	}

	@Test
	void rejectsNullClock() {
		assertThatThrownBy(() -> new StuckOrderDetector(
				null,
				THRESHOLD,
				resolutionProcessor(),
				detectionProcessor()
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("clock is required");
	}

	@Test
	void rejectsNullThreshold() {
		assertThatThrownBy(() -> new StuckOrderDetector(
				FIXED_CLOCK,
				null,
				resolutionProcessor(),
				detectionProcessor()
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("threshold must be greater than zero");
	}

	@Test
	void rejectsZeroThreshold() {
		assertThatThrownBy(() -> new StuckOrderDetector(
				FIXED_CLOCK,
				Duration.ZERO,
				resolutionProcessor(),
				detectionProcessor()
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("threshold must be greater than zero");
	}

	@Test
	void rejectsNegativeThreshold() {
		assertThatThrownBy(() -> new StuckOrderDetector(
				FIXED_CLOCK,
				Duration.ofMinutes(-1),
				resolutionProcessor(),
				detectionProcessor()
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("threshold must be greater than zero");
	}

	@Test
	void rejectsNullResolutionProcessor() {
		assertThatThrownBy(() -> new StuckOrderDetector(
				FIXED_CLOCK,
				THRESHOLD,
				null,
				detectionProcessor()
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("resolutionProcessor is required");
	}

	@Test
	void rejectsNullDetectionProcessor() {
		assertThatThrownBy(() -> new StuckOrderDetector(
				FIXED_CLOCK,
				THRESHOLD,
				resolutionProcessor(),
				null
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("detectionProcessor is required");
	}

	private static StuckOrderResolutionProcessor resolutionProcessor() {
		return new StuckOrderResolutionProcessor(new NoopOrderInspectionRepository(), 1);
	}

	private static StuckOrderDetectionProcessor detectionProcessor() {
		return new StuckOrderDetectionProcessor(
				new NoopOrderRepository(),
				new NoopOrderInspectionRepository(),
				new NoopOrderInspectionIdGenerator(),
				1
		);
	}

	private static class CapturingResolutionProcessor extends StuckOrderResolutionProcessor {

		private final List<String> calls;
		private Instant resolvedAt;

		private CapturingResolutionProcessor(List<String> calls) {
			super(new NoopOrderInspectionRepository(), 1);
			this.calls = calls;
		}

		@Override
		public void resolveResolvableStuckOrders(Instant resolvedAt) {
			calls.add("resolution");
			this.resolvedAt = resolvedAt;
		}
	}

	private static class CapturingDetectionProcessor extends StuckOrderDetectionProcessor {

		private final List<String> calls;
		private Instant cutoff;
		private Instant detectedAt;

		private CapturingDetectionProcessor(List<String> calls) {
			super(
					new NoopOrderRepository(),
					new NoopOrderInspectionRepository(),
					new NoopOrderInspectionIdGenerator(),
					1
			);
			this.calls = calls;
		}

		@Override
		public void recordNewStuckOrders(Instant cutoff, Instant detectedAt) {
			calls.add("detection");
			this.cutoff = cutoff;
			this.detectedAt = detectedAt;
		}
	}

	private static class NoopOrderRepository implements OrderRepository {

		@Override
		public Optional<Order> findById(OrderId orderId) {
			return Optional.empty();
		}

		@Override
		public List<Order> findStuckOrderCandidates(Collection<OrderStatus> statuses, Instant cutoff, int limit) {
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

	private static class NoopOrderInspectionIdGenerator implements OrderInspectionIdGenerator {

		@Override
		public String generate() {
			return "inspection-001";
		}
	}
}
