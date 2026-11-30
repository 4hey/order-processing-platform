package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.Instant;
import java.util.List;

public record CustomerOrderView(
        String orderId,
        String paymentMethodId,
        List<OrderLineView> orderLines,
        String status,
        Instant statusChangedAt,
        String cancellationReason
) {
}
