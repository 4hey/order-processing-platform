package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.time.Instant;
import java.util.List;

public record CustomerOrderListResponse(List<CustomerOrderSummaryResponse> items, String nextCursor) {
    public record CustomerOrderSummaryResponse(
            String orderId,
            String status,
            Instant createdAt,
            Instant statusChangedAt
    ) {
    }
}
