package io.github._hey.order_processing_platform.ordering.application.exception;

public class OrderNotFoundException extends ApplicationException {

    public OrderNotFoundException() {
        super("The specified order was not found.");
    }
}
