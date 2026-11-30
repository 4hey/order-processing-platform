package io.github._hey.order_processing_platform.ordering.application.exception;

public class InvalidOrderListCursorException extends ApplicationException {

    public InvalidOrderListCursorException() {
        super("cursor is invalid");
    }
}
