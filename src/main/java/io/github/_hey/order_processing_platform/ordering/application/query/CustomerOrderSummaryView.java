package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.Instant;

public record CustomerOrderSummaryView(
        String orderId,
        String status,
        Instant createdAt,
        Instant statusChangedAt
) {
}
