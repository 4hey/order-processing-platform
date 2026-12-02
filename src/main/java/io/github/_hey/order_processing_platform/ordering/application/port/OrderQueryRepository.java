package io.github._hey.order_processing_platform.ordering.application.port;

import java.util.List;
import java.util.Optional;

import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public interface OrderQueryRepository {

    Optional<CustomerOrderView> findCustomerOrder(CustomerId customerId, OrderId orderId);

    Optional<OperatorOrderView> findOperatorOrder(OrderId orderId);

    List<CustomerOrderSummaryView> findCustomerOrders(
            CustomerId customerId,
            OrderListCursor cursor,
            int fetchLimit
    );

    List<OperatorOrderSummaryView> findIncompleteOrders(OrderListCursor cursor, int fetchLimit);
}
