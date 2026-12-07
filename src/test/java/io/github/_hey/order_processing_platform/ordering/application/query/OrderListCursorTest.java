package io.github._hey.order_processing_platform.ordering.application.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;

class OrderListCursorTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void createsCursor() {
        OrderListCursor cursor = new OrderListCursor(CREATED_AT, "00000000-0000-0000-0000-000000000001");

        assertThat(cursor.createdAt()).isEqualTo(CREATED_AT);
        assertThat(cursor.orderId()).isEqualTo("00000000-0000-0000-0000-000000000001");
    }

    @Test
    void rejectsCreatedAtBelowOffsetDateTimeRange() {
        assertThatThrownBy(() -> new OrderListCursor(Instant.MIN, "00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(InvalidOrderListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsCreatedAtAboveOffsetDateTimeRange() {
        assertThatThrownBy(() -> new OrderListCursor(Instant.MAX, "00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(InvalidOrderListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsMissingCreatedAt() {
        assertThatThrownBy(() -> new OrderListCursor(null, "00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(InvalidOrderListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsMissingOrderId() {
        assertThatThrownBy(() -> new OrderListCursor(CREATED_AT, null))
                .isInstanceOf(InvalidOrderListCursorException.class)
                .hasMessage("cursor is invalid");
    }

    @Test
    void rejectsBlankOrderId() {
        assertThatThrownBy(() -> new OrderListCursor(CREATED_AT, " "))
                .isInstanceOf(InvalidOrderListCursorException.class)
                .hasMessage("cursor is invalid");
    }
}
