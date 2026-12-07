package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.Instant;

public record InspectionIssueSummaryView(
        String id, String orderId, String orderStatus, String issueType, String issueReason, Instant detectedAt
) {
}
