package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.time.Instant;
import java.util.List;

public record OperatorOrderListResponse(List<OperatorOrderSummaryResponse> items, String nextCursor) {

    public record OperatorOrderSummaryResponse(
            String orderId, String status, Instant createdAt, Instant statusChangedAt, boolean hasUnresolvedIssue
    ) {
    }
}
