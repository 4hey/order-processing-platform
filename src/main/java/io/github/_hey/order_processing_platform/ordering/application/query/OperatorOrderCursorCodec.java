package io.github._hey.order_processing_platform.ordering.application.query;

import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

@Component
public class OperatorOrderCursorCodec {

    private static final String TYPE = "operator-orders";

    private final OrderListCursorCodec orderListCursorCodec;

    public OperatorOrderCursorCodec(ObjectMapper objectMapper) {
        this.orderListCursorCodec = new OrderListCursorCodec(objectMapper, TYPE);
    }

    public String encode(OrderListCursor cursor) {
        return orderListCursorCodec.encode(cursor);
    }

    public OrderListCursor decode(String encodedCursor) {
        return orderListCursorCodec.decode(encodedCursor);
    }
}
