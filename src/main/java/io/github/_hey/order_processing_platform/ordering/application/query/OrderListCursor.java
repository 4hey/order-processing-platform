package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;

public record OrderListCursor(Instant createdAt, String orderId) {

    public OrderListCursor {
        if (createdAt == null || orderId == null || orderId.isBlank()) {
            throw new InvalidOrderListCursorException();
        }

        try {
            createdAt.atOffset(ZoneOffset.UTC);
        } catch (DateTimeException exception) {
            throw new InvalidOrderListCursorException();
        }
    }
}
