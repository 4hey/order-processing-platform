package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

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

import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionListCursor;

@SpringBootTest
@Testcontainers
class JooqOrderInspectionQueryRepositoryIntegrationTest {

    private static final Instant DETECTED_AT = Instant.parse("2026-01-01T00:00:00.123456Z");
    private static final Instant LATER = DETECTED_AT.plusNanos(1_000);

    @Container
    @ServiceConnection
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("postgres:16-alpine")
    );

    @Autowired
    private OrderInspectionQueryRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void deleteRows() {
        jdbcTemplate.update("DELETE FROM order_inspection_views");
        jdbcTemplate.update("DELETE FROM orders");
    }

    @Test
    void listsUnresolvedIssuesInDetectionOrderAndPreservesRecordedOrderStatus() {
        var confirmedAt = LATER.atOffset(ZoneOffset.UTC);
        jdbcTemplate.update("""
                INSERT INTO orders (
                    order_id, customer_id, payment_method_id, status, created_at, status_changed_at, confirmed_at, version
                ) VALUES ('order-001', 'customer', 'payment', 'CONFIRMED', ?, ?, ?, 0)
                """, DETECTED_AT.atOffset(ZoneOffset.UTC), confirmedAt, confirmedAt);

        var missingOrder = new InspectionIssueSummaryView(
                "issue-b", null, null, "INVALID_MESSAGE", "Invalid payload", DETECTED_AT
        );
        var stuckOrder = new InspectionIssueSummaryView(
                "issue-a", "order-001", "RECEIVED", "STUCK_ORDER", "Order stalled", DETECTED_AT
        );
        var laterIssue = new InspectionIssueSummaryView(
                "issue-0", null, null, "CONFLICTING_MESSAGE", "Conflicting message", LATER
        );
        var resolvedIssue = new InspectionIssueSummaryView(
                "resolved", null, null, "INVALID_MESSAGE", "Already resolved", DETECTED_AT
        );
        insert(laterIssue, false);
        insert(missingOrder, false);
        insert(stuckOrder, false);
        insert(resolvedIssue, true);

        assertThat(repository.findUnresolvedIssues(null, 10)).containsExactly(stuckOrder, missingOrder, laterIssue);
    }

    @Test
    void fetchesRecordsStrictlyAfterTheInspectionCursorWithoutOverlapOrGaps() {
        insert(new InspectionIssueSummaryView(
                "issue-001", null, null, "INVALID_MESSAGE", "Invalid payload", DETECTED_AT
        ), false);
        insert(new InspectionIssueSummaryView(
                "issue-002", "order-001", "RECEIVED", "STUCK_ORDER", "Order stalled", LATER
        ), false);
        insert(new InspectionIssueSummaryView(
                "issue-003", null, null, "CONFLICTING_MESSAGE", "Conflicting message", LATER
        ), false);
        insert(new InspectionIssueSummaryView(
                "issue-004", null, null, "INVALID_MESSAGE", "Invalid payload", LATER.plusNanos(1_000)
        ), false);

        List<InspectionIssueSummaryView> firstPage = repository.findUnresolvedIssues(null, 2);
        List<InspectionIssueSummaryView> secondPage = repository.findUnresolvedIssues(
                new InspectionListCursor(firstPage.getLast().detectedAt(), firstPage.getLast().id()), 2
        );

        assertThat(firstPage).extracting(InspectionIssueSummaryView::id)
                .containsExactly("issue-001", "issue-002");
        assertThat(secondPage).extracting(InspectionIssueSummaryView::id)
                .containsExactly("issue-003", "issue-004");
    }

    @Test
    void returnsEmptyListWhenThereAreNoInspections() {
        assertThat(repository.findUnresolvedIssues(null, 10)).isEmpty();
    }

    private void insert(InspectionIssueSummaryView issue, boolean resolved) {
        var detectedAt = issue.detectedAt().atOffset(ZoneOffset.UTC);
        jdbcTemplate.update("""
                INSERT INTO order_inspection_views (
                    id, order_id, order_status, issue_type, issue_key, issue_reason, detected_at, resolved, resolved_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, issue.id(), issue.orderId(), issue.orderStatus(), issue.issueType(), issue.id(), issue.issueReason(),
                detectedAt, resolved, resolved ? detectedAt : null);
    }
}
