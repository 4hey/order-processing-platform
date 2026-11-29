package io.github._hey.order_processing_platform.ordering.presentation.rest;

public class InvalidRequestParameterException extends RuntimeException {

    public InvalidRequestParameterException(String message) {
        super(message);
    }
}
