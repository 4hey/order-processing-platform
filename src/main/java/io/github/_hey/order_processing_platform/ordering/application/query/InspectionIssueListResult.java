package io.github._hey.order_processing_platform.ordering.application.query;

import java.util.List;

public record InspectionIssueListResult(List<InspectionIssueSummaryView> items, String nextCursor) {
}
