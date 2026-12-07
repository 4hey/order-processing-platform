package io.github._hey.order_processing_platform.ordering.application.exception;

public class InvalidInspectionListLimitException extends ApplicationException {

    public InvalidInspectionListLimitException() {
        super("limit must be between 1 and 100");
    }
}
