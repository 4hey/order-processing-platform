package io.github._hey.order_processing_platform.ordering.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;
import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListLimitException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderCursorCodec;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

@Service
@Transactional(readOnly = true)
public class CustomerOrderQueryService {

    private static final int DEFAULT_LIMIT = 20;

    private final OrderQueryRepository orderQueryRepository;
    private final CustomerOrderCursorCodec cursorCodec;

    public CustomerOrderQueryService(OrderQueryRepository orderQueryRepository, CustomerOrderCursorCodec cursorCodec) {
        this.orderQueryRepository = orderQueryRepository;
        this.cursorCodec = cursorCodec;
    }

    public CustomerOrderView getOrder(String customerId, String orderId) {
        return orderQueryRepository.findCustomerOrder(CustomerId.of(customerId), OrderId.of(orderId))
                .orElseThrow(OrderNotFoundException::new);
    }

    public CustomerOrderListResult listOrders(String customerId, Integer limit, String encodedCursor) {
        int pageSize = limit == null ? DEFAULT_LIMIT : limit;
        if (pageSize < 1 || pageSize > 100) {
            throw new InvalidOrderListLimitException();
        }
        OrderListCursor cursor = encodedCursor == null ? null : cursorCodec.decode(encodedCursor);
        List<CustomerOrderSummaryView> fetched = orderQueryRepository.findCustomerOrders(
                CustomerId.of(customerId), cursor, pageSize + 1
        );
        boolean hasNext = fetched.size() > pageSize;
        List<CustomerOrderSummaryView> items = hasNext ? fetched.subList(0, pageSize) : fetched;
        String nextCursor = hasNext
                ? cursorCodec.encode(new OrderListCursor(items.getLast().createdAt(), items.getLast().orderId()))
                : null;
        return new CustomerOrderListResult(List.copyOf(items), nextCursor);
    }
}
