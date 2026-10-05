package io.github._hey.order_processing_platform.ordering.application.port;

import java.util.List;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;

public interface OrderInspectionRepository {

	void save(OrderInspectionView inspectionView);

	boolean existsUnresolvedIssue(IssueType issueType, String issueKey);

	List<OrderInspectionView> findResolvableStuckOrders(int limit);
}
