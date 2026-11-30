package io.github._hey.order_processing_platform.ordering.application.exception;

public class OrderListCursorDecodingException extends ApplicationException {

    public OrderListCursorDecodingException(Throwable cause) {
        super("Failed to decode order cursor.", cause);
    }
}
