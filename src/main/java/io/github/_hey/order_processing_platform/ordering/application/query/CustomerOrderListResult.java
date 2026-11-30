package io.github._hey.order_processing_platform.ordering.application.query;

import java.util.List;

public record CustomerOrderListResult(List<CustomerOrderSummaryView> items, String nextCursor) {
}
