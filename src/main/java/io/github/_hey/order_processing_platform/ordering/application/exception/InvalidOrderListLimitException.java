package io.github._hey.order_processing_platform.ordering.application.exception;

public class InvalidOrderListLimitException extends ApplicationException {

    public InvalidOrderListLimitException() {
        super("limit must be between 1 and 100");
    }
}
