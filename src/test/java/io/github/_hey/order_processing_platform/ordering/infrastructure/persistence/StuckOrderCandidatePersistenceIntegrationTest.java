package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import jakarta.persistence.EntityManager;

@SpringBootTest
@Testcontainers
class StuckOrderCandidatePersistenceIntegrationTest {

	private static final Instant CREATED_AT = Instant.parse("2026-07-27T09:00:00Z");
	private static final Instant CUTOFF = Instant.parse("2026-07-27T10:00:00Z");
	private static final Instant RESOLVED_AT = Instant.parse("2026-07-27T10:10:00Z");

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private OrderInspectionRepository orderInspectionRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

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
	@Transactional
	void findsStuckOrderCandidatesByTargetStatusCutoffUnresolvedInspectionOrderAndLimit() {
		insertOrder("order-001", "AWAITING_PAYMENT_CONFIRMATION", CUTOFF.minusSeconds(50), null, null);
		insertOrder("order-002", "AWAITING_INVENTORY_RESERVATION", CUTOFF.minusSeconds(40), null, null);
		insertOrder("order-003", "AWAITING_PAYMENT_CONFIRMATION", CUTOFF.minusSeconds(30), null, null);
		insertOrder("order-at-cutoff", "AWAITING_PAYMENT_CONFIRMATION", CUTOFF, null, null);
		insertOrder("order-after-cutoff", "AWAITING_INVENTORY_RESERVATION", CUTOFF.plusSeconds(1), null, null);
		insertOrder("order-confirmed", "CONFIRMED", CUTOFF.minusSeconds(60), CUTOFF.minusSeconds(60), null);
		insertOrder("order-cancelled", "CANCELLED", CUTOFF.minusSeconds(70), null, CUTOFF.minusSeconds(70));
		insertInspectionView(
				"inspection-001",
				"order-002",
				"AWAITING_INVENTORY_RESERVATION",
				IssueType.STUCK_ORDER.name(),
				false
		);

		List<Order> candidates = orderRepository.findStuckOrderCandidates(
				List.of(
						OrderStatus.AWAITING_INVENTORY_RESERVATION,
						OrderStatus.AWAITING_PAYMENT_CONFIRMATION
				),
				CUTOFF,
				2
		);

		assertThat(candidates)
				.extracting(order -> order.orderId().value())
				.containsExactly("order-001", "order-003");
		assertThat(candidates)
				.extracting(order -> order.statusChangedAt())
				.containsExactly(CUTOFF.minusSeconds(50), CUTOFF.minusSeconds(30));
	}

	@Test
	@Transactional
	void saveUpdatesResolvedFieldsAndKeepsSnapshotFields() {
		insertDetailedInspectionView();
		OrderInspectionView updatedView = OrderInspectionView.reconstruct(
				"inspection-001",
				"order-updated",
				"CONFIRMED",
				IssueType.STUCK_ORDER,
				"order-updated:CONFIRMED",
				"updated issue reason",
				null,
				null,
				null,
				null,
				null,
				null,
				CUTOFF.plusSeconds(1),
				"updated suggested action",
				true,
				RESOLVED_AT
		);

		orderInspectionRepository.save(updatedView);
		entityManager.flush();

		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM order_inspection_views
						WHERE id = ?
						  AND order_id = ?
						  AND order_status = ?
						  AND issue_type = ?
						  AND issue_key = ?
						  AND issue_reason = ?
						  AND event_type = ?
						  AND outbox_message_id = ?
						  AND message_id = ?
						  AND consumer_name = ?
						  AND publish_failure_count = ?
						  AND last_error = ?
						  AND detected_at = ?
						  AND suggested_action = ?
						  AND resolved = true
						  AND resolved_at = ?
						""",
				Integer.class,
				"inspection-001",
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.OUTBOX_PUBLISH_FAILED.name(),
				"outbox-001",
				"original issue reason",
				"PaymentConfirmationRequired",
				"outbox-001",
				"message-001",
				"payment-confirmation-listener",
				3,
				"original last error",
				Timestamp.from(CUTOFF.minusSeconds(30)),
				"original suggested action",
				Timestamp.from(RESOLVED_AT)
		)).isEqualTo(1);
	}

	@Test
	@Transactional
	void resolvedPastStuckOrderDoesNotBlockNewCandidate() {
		insertOrder("order-001", "AWAITING_PAYMENT_CONFIRMATION", CUTOFF.minusSeconds(50), null, null);
		insertInspectionView(
				"inspection-resolved",
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER.name(),
				true
		);

		List<Order> candidates = orderRepository.findStuckOrderCandidates(
				List.of(OrderStatus.AWAITING_PAYMENT_CONFIRMATION),
				CUTOFF,
				10
		);

		assertThat(candidates)
				.extracting(order -> order.orderId().value())
				.containsExactly("order-001");
	}

	@Test
	@Transactional
	void findsResolvableStuckOrdersByChangedCurrentOrderStatusAndLimit() {
		insertOrder("order-001", "CONFIRMED", CUTOFF.minusSeconds(50), CUTOFF.minusSeconds(50), null);
		insertOrder("order-002", "CANCELLED", CUTOFF.minusSeconds(40), null, CUTOFF.minusSeconds(40));
		insertOrder("order-003", "CONFIRMED", CUTOFF.minusSeconds(30), CUTOFF.minusSeconds(30), null);
		insertOrder("order-still-stuck", "AWAITING_PAYMENT_CONFIRMATION", CUTOFF.minusSeconds(20), null, null);
		insertInspectionView(
				"inspection-001",
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER.name(),
				false,
				CUTOFF.minusSeconds(30)
		);
		insertInspectionView(
				"inspection-002",
				"order-002",
				"AWAITING_INVENTORY_RESERVATION",
				IssueType.STUCK_ORDER.name(),
				false,
				CUTOFF.minusSeconds(20)
		);
		insertInspectionView(
				"inspection-003",
				"order-003",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER.name(),
				false,
				CUTOFF.minusSeconds(10)
		);
		insertInspectionView(
				"inspection-still-stuck",
				"order-still-stuck",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER.name(),
				false,
				CUTOFF.minusSeconds(40)
		);

		List<OrderInspectionView> resolvableViews = orderInspectionRepository.findResolvableStuckOrders(2);

		assertThat(resolvableViews)
				.extracting(OrderInspectionView::id)
				.containsExactly("inspection-001", "inspection-002");
	}

	@Test
	@Transactional
	void findResolvableStuckOrdersExcludesIssuesOtherThanStuckOrder() {
		insertOrder("order-001", "CONFIRMED", CUTOFF.minusSeconds(50), CUTOFF.minusSeconds(50), null);
		insertInspectionView(
				"inspection-stuck",
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.STUCK_ORDER.name(),
				false,
				CUTOFF.minusSeconds(20)
		);
		insertInspectionView(
				"inspection-outbox",
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.OUTBOX_PUBLISH_FAILED.name(),
				false,
				CUTOFF.minusSeconds(30)
		);

		List<OrderInspectionView> resolvableViews = orderInspectionRepository.findResolvableStuckOrders(10);

		assertThat(resolvableViews)
				.extracting(OrderInspectionView::id)
				.containsExactly("inspection-stuck");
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
						    status,
						    cancellation_reason,
						    created_at,
						    status_changed_at,
						    confirmed_at,
						    cancelled_at,
						    version
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				orderId,
				"customer-001",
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
			boolean resolved
	) {
		insertInspectionView(id, orderId, orderStatus, issueType, resolved, CUTOFF.minusSeconds(10));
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
						    resolved,
						    resolved_at
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				id,
				orderId,
				orderStatus,
				issueType,
				orderId + ":" + orderStatus,
				"order stayed in an intermediate status longer than the configured threshold",
				Timestamp.from(detectedAt),
				resolved,
				resolved ? Timestamp.from(RESOLVED_AT) : null
		);
	}

	private void insertDetailedInspectionView() {
		jdbcTemplate.update(
				"""
						INSERT INTO order_inspection_views (
						    id,
						    order_id,
						    order_status,
						    issue_type,
						    issue_key,
						    issue_reason,
						    event_type,
						    outbox_message_id,
						    message_id,
						    consumer_name,
						    publish_failure_count,
						    last_error,
						    detected_at,
						    suggested_action,
						    resolved,
						    resolved_at
						)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
						""",
				"inspection-001",
				"order-001",
				"AWAITING_PAYMENT_CONFIRMATION",
				IssueType.OUTBOX_PUBLISH_FAILED.name(),
				"outbox-001",
				"original issue reason",
				"PaymentConfirmationRequired",
				"outbox-001",
				"message-001",
				"payment-confirmation-listener",
				3,
				"original last error",
				Timestamp.from(CUTOFF.minusSeconds(30)),
				"original suggested action",
				false,
				null
		);
	}
}
