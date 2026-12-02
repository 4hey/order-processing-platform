package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

@SpringBootTest
@Testcontainers
class JooqOperatorOrderQueryRepositoryIntegrationTest {

    private static final Instant JAN_1 = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant JAN_2 = Instant.parse("2026-01-02T00:00:00Z");
    private static final Instant JAN_3 = Instant.parse("2026-01-03T00:00:00Z");

    @Container
    @ServiceConnection
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("postgres:16-alpine")
    );

    @Autowired
    private OrderQueryRepository orderQueryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void deleteRows() {
        jdbcTemplate.update("DELETE FROM order_inspection_views");
        jdbcTemplate.update("DELETE FROM order_lines");
        jdbcTemplate.update("DELETE FROM orders");
    }

    @Test
    void findsOperatorOrderWithOrderedLinesAndOnlyUnresolvedInspections() {
        insertOrder("order-001", "CANCELLED", JAN_1, "PAYMENT_FAILED");
        insertLine("order-001", 2, "product-002");
        insertLine("order-001", 1, "product-001");
        insertInspection("issue-resolved", "order-001", true, JAN_1);
        insertInspection("issue-later", "order-001", false, JAN_2);
        insertInspection("issue-same-time-b", "order-001", false, JAN_1);
        insertInspection("issue-same-time-a", "order-001", false, JAN_1);
        insertInspection("issue-other", "order-002", false, JAN_3);

        OperatorOrderView order = orderQueryRepository.findOperatorOrder(OrderId.of("order-001"))
                .orElseThrow();

        assertThat(order.orderId()).isEqualTo("order-001");
        assertThat(order.paymentMethodId()).isEqualTo("payment");
        assertThat(order.status()).isEqualTo("CANCELLED");
        assertThat(order.statusChangedAt()).isEqualTo(JAN_1);
        assertThat(order.cancellationReason()).isEqualTo("PAYMENT_FAILED");
        assertThat(order.orderLines()).extracting(line -> line.productId())
                .containsExactly("product-001", "product-002");
        assertThat(order.orderLines()).extracting(line -> line.quantity())
                .containsExactly(1, 1);
        assertThat(order.inspectionIssues()).extracting(issue -> issue.id())
                .containsExactly("issue-same-time-a", "issue-same-time-b", "issue-later");
        var issue = order.inspectionIssues().getLast();
        assertThat(issue.issueType()).isEqualTo("STUCK_ORDER");
        assertThat(issue.issueReason()).isEqualTo("stuck");
        assertThat(issue.eventType()).isEqualTo("OrderReceived");
        assertThat(issue.outboxMessageId()).isEqualTo("outbox-001");
        assertThat(issue.messageId()).isEqualTo("message-001");
        assertThat(issue.consumerName()).isEqualTo("consumer-001");
        assertThat(issue.publishFailureCount()).isEqualTo(2);
        assertThat(issue.lastError()).isEqualTo("last error");
        assertThat(issue.detectedAt()).isEqualTo(JAN_2);
        assertThat(issue.suggestedAction()).isEqualTo("check the order");
    }

    @Test
    void returnsEmptyWhenSpecifiedOperatorOrderDoesNotExist() {
        insertOrder("order-001", "CONFIRMED", JAN_1, null);

        assertThat(orderQueryRepository.findOperatorOrder(OrderId.of("order-999")))
                .isEmpty();
    }

    @Test
    void listsOnlyIncompleteOrdersWithIssueFlagAndAscendingOrder() {
        insertOrder("order-b", "RECEIVED", JAN_1, null);
        insertOrder("order-a", "AWAITING_INVENTORY_RESERVATION", JAN_1, null);
        insertOrder("order-c", "AWAITING_PAYMENT_CONFIRMATION", JAN_2, null);
        insertOrder("order-d", "CONFIRMED", JAN_3, null);
        insertOrder("order-e", "CANCELLED", JAN_3, "PAYMENT_FAILED");
        insertInspection("issue-open", "order-a", false, JAN_1);
        insertInspection("issue-resolved", "order-b", true, JAN_1);

        List<OperatorOrderSummaryView> orders = orderQueryRepository.findIncompleteOrders(null, 10);

        assertThat(orders)
                .extracting(
                        OperatorOrderSummaryView::orderId,
                        OperatorOrderSummaryView::status,
                        OperatorOrderSummaryView::createdAt,
                        OperatorOrderSummaryView::statusChangedAt,
                        OperatorOrderSummaryView::hasUnresolvedIssue
                )
                .containsExactly(
                        tuple("order-a", "AWAITING_INVENTORY_RESERVATION", JAN_1, JAN_1, true),
                        tuple("order-b", "RECEIVED", JAN_1, JAN_1, false),
                        tuple("order-c", "AWAITING_PAYMENT_CONFIRMATION", JAN_2, JAN_2, false)
                );
    }

    @Test
    void fetchesRecordsStrictlyAfterTheOperatorCursorWithoutOverlapOrGaps() {
        insertOrder("order-001", "RECEIVED", JAN_1, null);
        insertOrder("order-002", "RECEIVED", JAN_2, null);
        insertOrder("order-003", "RECEIVED", JAN_2, null);
        insertOrder("order-004", "RECEIVED", JAN_3, null);

        List<OperatorOrderSummaryView> firstPage = orderQueryRepository.findIncompleteOrders(null, 2);
        List<OperatorOrderSummaryView> secondPage = orderQueryRepository.findIncompleteOrders(
                new OrderListCursor(firstPage.getLast().createdAt(), firstPage.getLast().orderId()), 2
        );

        assertThat(firstPage).extracting(OperatorOrderSummaryView::orderId)
                .containsExactly("order-001", "order-002");
        assertThat(secondPage).extracting(OperatorOrderSummaryView::orderId)
                .containsExactly("order-003", "order-004");
    }

    private void insertOrder(String orderId, String status, Instant createdAt, String cancellationReason) {
        boolean cancelled = "CANCELLED".equals(status);
        boolean confirmed = "CONFIRMED".equals(status);
        jdbcTemplate.update(
                """
                        INSERT INTO orders (
                            order_id, customer_id, payment_method_id, status, cancellation_reason,
                            created_at, status_changed_at, confirmed_at, cancelled_at, version
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                orderId, "customer", "payment", status, cancellationReason,
                createdAt.atOffset(ZoneOffset.UTC), createdAt.atOffset(ZoneOffset.UTC),
                confirmed ? createdAt.atOffset(ZoneOffset.UTC) : null,
                cancelled ? createdAt.atOffset(ZoneOffset.UTC) : null,
                0L
        );
    }

    private void insertLine(String orderId, int lineNo, String productId) {
        jdbcTemplate.update(
                "INSERT INTO order_lines (order_id, line_no, product_id, quantity) VALUES (?, ?, ?, ?)",
                orderId, lineNo, productId, 1
        );
    }

    private void insertInspection(String id, String orderId, boolean resolved, Instant detectedAt) {
        jdbcTemplate.update(
                """
                        INSERT INTO order_inspection_views (
                            id, order_id, issue_type, issue_key, issue_reason, event_type, outbox_message_id,
                            message_id, consumer_name, publish_failure_count, last_error, detected_at,
                            suggested_action, resolved, resolved_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                id, orderId, "STUCK_ORDER", id, "stuck", "OrderReceived", "outbox-001", "message-001",
                "consumer-001", 2, "last error", detectedAt.atOffset(ZoneOffset.UTC), "check the order", resolved,
                resolved ? detectedAt.atOffset(ZoneOffset.UTC) : null
        );
    }
}
