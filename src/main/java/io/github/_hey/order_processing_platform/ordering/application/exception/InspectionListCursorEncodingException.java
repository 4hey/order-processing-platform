package io.github._hey.order_processing_platform.ordering.application.exception;

public class InspectionListCursorEncodingException extends ApplicationException {

    public InspectionListCursorEncodingException(Throwable cause) {
        super("Failed to encode inspection cursor.", cause);
    }
}
