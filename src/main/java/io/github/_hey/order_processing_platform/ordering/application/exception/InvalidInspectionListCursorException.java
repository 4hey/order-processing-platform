package io.github._hey.order_processing_platform.ordering.application.exception;

public class InvalidInspectionListCursorException extends ApplicationException {

    public InvalidInspectionListCursorException() {
        super("cursor is invalid");
    }
}
