package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.time.Instant;
import java.util.List;

public record InspectionIssueListResponse(
        List<InspectionIssueSummaryResponse> items,
        String nextCursor
) {

    public record InspectionIssueSummaryResponse(
            String id,
            String orderId,
            String orderStatus,
            String issueType,
            String issueReason,
            Instant detectedAt
    ) {
    }
}
