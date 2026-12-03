package io.github._hey.order_processing_platform.ordering.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListLimitException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderCursorCodec;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

@Service
@Transactional(readOnly = true)
public class OperatorOrderQueryService {

    private static final int DEFAULT_LIMIT = 20;

    private final OrderQueryRepository orderQueryRepository;
    private final OperatorOrderCursorCodec cursorCodec;

    public OperatorOrderQueryService(OrderQueryRepository orderQueryRepository, OperatorOrderCursorCodec cursorCodec) {
        this.orderQueryRepository = orderQueryRepository;
        this.cursorCodec = cursorCodec;
    }

    public OperatorOrderView getOrder(String orderId) {
        return orderQueryRepository.findOperatorOrder(OrderId.of(orderId))
                .orElseThrow(OrderNotFoundException::new);
    }

    public OperatorOrderListResult listIncompleteOrders(Integer limit, String encodedCursor) {
        int pageSize = limit == null ? DEFAULT_LIMIT : limit;
        if (pageSize < 1 || pageSize > 100) {
            throw new InvalidOrderListLimitException();
        }
        OrderListCursor cursor = encodedCursor == null ? null : cursorCodec.decode(encodedCursor);
        List<OperatorOrderSummaryView> fetched = orderQueryRepository.findIncompleteOrders(cursor, pageSize + 1);
        boolean hasNext = fetched.size() > pageSize;
        List<OperatorOrderSummaryView> items = hasNext ? fetched.subList(0, pageSize) : fetched;
        String nextCursor = hasNext
                ? cursorCodec.encode(new OrderListCursor(items.getLast().createdAt(), items.getLast().orderId()))
                : null;
        return new OperatorOrderListResult(List.copyOf(items), nextCursor);
    }
}
