package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListCursorException;

public record InspectionListCursor(Instant detectedAt, String id) {

    public InspectionListCursor {
        if (detectedAt == null || id == null || id.isBlank()) {
            throw new InvalidInspectionListCursorException();
        }

        try {
            detectedAt.atOffset(ZoneOffset.UTC);
        } catch (DateTimeException exception) {
            throw new InvalidInspectionListCursorException();
        }
    }
}
