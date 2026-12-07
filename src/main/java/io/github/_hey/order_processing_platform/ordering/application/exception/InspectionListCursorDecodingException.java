package io.github._hey.order_processing_platform.ordering.application.exception;

public class InspectionListCursorDecodingException extends ApplicationException {

    public InspectionListCursorDecodingException(Throwable cause) {
        super("Failed to decode inspection cursor.", cause);
    }
}
