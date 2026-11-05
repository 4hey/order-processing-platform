package io.github._hey.order_processing_platform.ordering.presentation.rest;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ValidationError(
        String detail,
        String pointer
) {
}
