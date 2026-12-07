package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import jakarta.validation.ConstraintViolationException;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListLimitException;
import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListLimitException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;

@RestControllerAdvice
public class RestExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(RestExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiProblemDetails> handleValidation(MethodArgumentNotValidException exception) {
        List<ValidationError> errors = exception.getBindingResult().getAllErrors().stream()
                .map(error -> new ValidationError(
                        validationMessage(error.getDefaultMessage()),
                        error instanceof FieldError fieldError ? toJsonPointer(fieldError.getField()) : null
                ))
                .toList();
        return problemResponse(
                HttpStatus.BAD_REQUEST,
                "/problems/validation-error",
                "Request validation failed",
                "One or more request fields are invalid.",
                errors
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiProblemDetails> handleUnreadableRequest(HttpMessageNotReadableException exception) {
        return problemResponse(
                HttpStatus.BAD_REQUEST,
                "/problems/invalid-request-body",
                "Invalid request body",
                "The request body could not be parsed.",
                null
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiProblemDetails> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException exception
    ) {
        return problemResponse(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "/problems/unsupported-media-type",
                "Unsupported Media Type",
                "The request content type is not supported.",
                null
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiProblemDetails> handleConstraintViolation(ConstraintViolationException exception) {
        List<ValidationError> errors = exception.getConstraintViolations().stream()
                .map(violation -> new ValidationError(validationMessage(violation.getMessage()), null))
                .toList();
        return problemResponse(
                HttpStatus.BAD_REQUEST,
                "/problems/validation-error",
                "Request validation failed",
                "One or more request parameters are invalid.",
                errors
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiProblemDetails> handleArgumentTypeMismatch(
            MethodArgumentTypeMismatchException exception
    ) {
        return problemResponse(
                HttpStatus.BAD_REQUEST,
                "/problems/validation-error",
                "Request validation failed",
                "One or more request parameters are invalid.",
                List.of(new ValidationError(validationMessage(typeMismatchMessage(exception.getName())), null))
        );
    }

    @ExceptionHandler({InvalidOrderListCursorException.class, InvalidOrderListLimitException.class,
            InvalidInspectionListCursorException.class, InvalidInspectionListLimitException.class,
            InvalidRequestParameterException.class})
    public ResponseEntity<ApiProblemDetails> handleInvalidParameter(RuntimeException exception) {
        return problemResponse(
                HttpStatus.BAD_REQUEST,
                "/problems/validation-error",
                "Request validation failed",
                "One or more request parameters are invalid.",
                List.of(new ValidationError(validationMessage(exception.getMessage()), null))
        );
    }

    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<ApiProblemDetails> handleOrderNotFound(OrderNotFoundException exception) {
        return problemResponse(
                HttpStatus.NOT_FOUND,
                "/problems/order-not-found",
                "Order not found",
                "The specified order was not found.",
                null
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiProblemDetails> handleUnexpected(Exception exception) throws Exception {
        if (exception instanceof ErrorResponse) {
            throw exception;
        }

        logger.error("Unexpected error while handling request", exception);
        return problemResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "/problems/internal-server-error",
                "Internal Server Error",
                "An unexpected error occurred.",
                null
        );
    }

    private static ResponseEntity<ApiProblemDetails> problemResponse(
            HttpStatus status,
            String type,
            String title,
            String detail,
            List<ValidationError> errors
    ) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(new ApiProblemDetails(type, title, status.value(), detail, errors));
    }

    private static String validationMessage(String message) {
        return message == null || message.isBlank() ? "Invalid request field." : message;
    }

    private static String typeMismatchMessage(String parameterName) {
        if ("limit".equals(parameterName)) {
            return "limit must be an integer";
        }
        return null;
    }

    private static String toJsonPointer(String fieldPath) {
        return "#/" + fieldPath
                .replaceAll("\\[([0-9]+)]", "/$1")
                .replace('.', '/');
    }
}
