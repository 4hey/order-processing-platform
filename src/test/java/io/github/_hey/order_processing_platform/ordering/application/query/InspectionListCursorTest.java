package io.github._hey.order_processing_platform.ordering.application.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListCursorException;

class InspectionListCursorTest {

    private static final Instant DETECTED_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void createsCursor() {
        InspectionListCursor cursor = new InspectionListCursor(DETECTED_AT, "00000000-0000-0000-0000-000000000001");

        assertThat(cursor.detectedAt()).isEqualTo(DETECTED_AT);
        assertThat(cursor.id()).isEqualTo("00000000-0000-0000-0000-000000000001");
    }

    @Test
    void rejectsDetectedAtBelowOffsetDateTimeRange() {
        assertThatThrownBy(() -> new InspectionListCursor(Instant.MIN, "00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(InvalidInspectionListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsDetectedAtAboveOffsetDateTimeRange() {
        assertThatThrownBy(() -> new InspectionListCursor(Instant.MAX, "00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(InvalidInspectionListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsMissingDetectedAt() {
        assertThatThrownBy(() -> new InspectionListCursor(null, "00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(InvalidInspectionListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsMissingId() {
        assertThatThrownBy(() -> new InspectionListCursor(DETECTED_AT, null))
                .isInstanceOf(InvalidInspectionListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsBlankId() {
        assertThatThrownBy(() -> new InspectionListCursor(DETECTED_AT, " "))
                .isInstanceOf(InvalidInspectionListCursorException.class)
                .hasMessage("cursor is invalid");
    }
}
