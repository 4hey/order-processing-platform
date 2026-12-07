package io.github._hey.order_processing_platform.ordering.application.port;

import java.util.List;

import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionListCursor;

public interface OrderInspectionQueryRepository {

    List<InspectionIssueSummaryView> findUnresolvedIssues(InspectionListCursor cursor, int fetchLimit);
}
