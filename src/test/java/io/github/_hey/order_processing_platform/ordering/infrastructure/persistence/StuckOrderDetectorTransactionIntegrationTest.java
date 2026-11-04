package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderDetector;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;

@SpringBootTest(properties = {
		"ordering.stuck-order-detector.scheduling.enabled=false",
		"ordering.stuck-order-detector.threshold=PT30M",
		"ordering.stuck-order-detector.detection-batch-size=10",
		"ordering.stuck-order-detector.resolution-batch-size=10"
})
@Testcontainers
class StuckOrderDetectorTransactionIntegrationTest {

	private static final Instant CREATED_AT = Instant.parse("2026-07-27T09:00:00Z");
	private static final Instant DETECTED_AT = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant CUTOFF = Instant.parse("2026-07-27T09:30:00Z");

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private StuckOrderDetector detector;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@BeforeEach
	void deleteRows() {
		jdbcTemplate.update("DELETE FROM order_inspection_views");
		jdbcTemplate.update("DELETE FROM order_lines");
		jdbcTemplate.update("DELETE FROM orders");
	}

	@Test
	void keepsResolutionCommittedAndRollsBackDetectionWhenDetectionFails() {
		insertOrder("order-resolvable", "CONFIRMED", CUTOFF.minusSeconds(20), CUTOFF.minusSeconds(20), null);
		insertOrder("order-detection", "AWAITING_PAYMENT_CONFIRMATION", CUTOFF.minusSeconds(10), null, null);
		insertInspectionView(
				"inspection-resolvable",
				"order-resolvable",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER.name(),
				false,
				CUTOFF.minusSeconds(30)
		);

		assertThatThrownBy(() -> detector.detect())
				.isInstanceOf(RuntimeException.class)
				.hasMessage("detection save failed");

		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM order_inspection_views
						WHERE id = ?
						  AND resolved = true
						  AND resolved_at = ?
						""",
				Integer.class,
				"inspection-resolvable",
				Timestamp.from(DETECTED_AT)
		)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM order_inspection_views
						WHERE order_id = ?
						  AND issue_type = ?
						""",
				Integer.class,
				"order-detection",
				IssueType.STUCK_ORDER.name()
		)).isZero();
	}

	private void insertOrder(
			String orderId,
			String status,
			Instant statusChangedAt,
			Instant confirmedAt,
			Instant cancelledAt
	) {
		jdbcTemplate.update(
				"""
						INSERT INTO orders (
						    order_id,
						    customer_id,
						    payment_method_id,
						    status,
						    cancellation_reason,
						    created_at,
						    status_changed_at,
						    confirmed_at,
						    cancelled_at,
						    version
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				orderId,
				"customer-001",
				"payment-method-001",
				status,
				cancelledAt == null ? null : "INVENTORY_SHORTAGE",
				Timestamp.from(CREATED_AT),
				Timestamp.from(statusChangedAt),
				confirmedAt == null ? null : Timestamp.from(confirmedAt),
				cancelledAt == null ? null : Timestamp.from(cancelledAt),
				0
		);
		jdbcTemplate.update(
				"""
						INSERT INTO order_lines (order_id, line_no, product_id, quantity)
						VALUES (?, ?, ?, ?)
						""",
				orderId,
				1,
				"product-001",
				1
		);
	}

	private void insertInspectionView(
			String id,
			String orderId,
			String orderStatus,
			String issueType,
			boolean resolved,
			Instant detectedAt
	) {
		jdbcTemplate.update(
				"""
						INSERT INTO order_inspection_views (
						    id,
						    order_id,
						    order_status,
						    issue_type,
						    issue_key,
						    issue_reason,
						    detected_at,
						    resolved
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?)
						""",
				id,
				orderId,
				orderStatus,
				issueType,
				orderId + ":" + orderStatus,
				"order stayed in an intermediate status longer than the configured threshold",
				Timestamp.from(detectedAt),
				resolved
		);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class StuckOrderDetectorTransactionIntegrationTestConfiguration {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(DETECTED_AT, ZoneOffset.UTC);
		}

		@Bean
		@Primary
		OrderInspectionIdGenerator fixedOrderInspectionIdGenerator() {
			return () -> "inspection-detection";
		}

		@Bean
		@Primary
		OrderInspectionRepository detectionFailingOrderInspectionRepository(
				SpringDataOrderInspectionViewJpaRepository repository
		) {
			return new DetectionFailingOrderInspectionRepository(new JpaOrderInspectionRepository(repository));
		}
	}

	private static class DetectionFailingOrderInspectionRepository implements OrderInspectionRepository {

		private final OrderInspectionRepository delegate;

		private DetectionFailingOrderInspectionRepository(OrderInspectionRepository delegate) {
			this.delegate = delegate;
		}

		@Override
		public void save(OrderInspectionView inspectionView) {
			delegate.save(inspectionView);
			if (inspectionView.issueType() == IssueType.STUCK_ORDER && !inspectionView.resolved()) {
				throw new RuntimeException("detection save failed");
			}
		}

		@Override
		public boolean existsUnresolvedIssue(OrderInspectionView inspectionView) {
			return delegate.existsUnresolvedIssue(inspectionView);
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return delegate.findResolvableStuckOrders(limit);
		}
	}
}
