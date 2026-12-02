package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.Instant;

public record OperatorOrderSummaryView(
        String orderId, String status, Instant createdAt, Instant statusChangedAt, boolean hasUnresolvedIssue
) {
}
