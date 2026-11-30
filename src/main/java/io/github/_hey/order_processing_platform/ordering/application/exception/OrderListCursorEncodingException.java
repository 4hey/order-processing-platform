package io.github._hey.order_processing_platform.ordering.application.exception;

public class OrderListCursorEncodingException extends ApplicationException {

    public OrderListCursorEncodingException(Throwable cause) {
        super("Failed to encode order cursor.", cause);
    }
}
