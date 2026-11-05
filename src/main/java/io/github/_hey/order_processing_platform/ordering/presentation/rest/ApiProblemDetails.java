package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiProblemDetails(
        String type,
        String title,
        int status,
        String detail,
        List<ValidationError> errors
) {
}
