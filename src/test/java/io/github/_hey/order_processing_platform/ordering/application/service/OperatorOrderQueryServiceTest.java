package io.github._hey.order_processing_platform.ordering.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListLimitException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderCursorCodec;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

class OperatorOrderQueryServiceTest {

    private final OrderQueryRepository repository = Mockito.mock(OrderQueryRepository.class);
    private final OperatorOrderCursorCodec cursorCodec = Mockito.mock(OperatorOrderCursorCodec.class);
    private final OperatorOrderQueryService service = new OperatorOrderQueryService(repository, cursorCodec);

    @Test
    void returnsOperatorOrderDetail() {
        OperatorOrderView view = new OperatorOrderView("order-001", "payment-001", List.of(),
                "CONFIRMED", Instant.parse("2026-01-01T00:00:00Z"), null, List.of());
        given(repository.findOperatorOrder(any())).willReturn(Optional.of(view));

        assertThat(service.getOrder("order-001")).isEqualTo(view);

        verify(repository).findOperatorOrder(OrderId.of("order-001"));
    }

    @Test
    void throwsNotFoundWhenOperatorOrderDoesNotExist() {
        given(repository.findOperatorOrder(any())).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getOrder("order-001"))
                .isInstanceOf(OrderNotFoundException.class);

        verify(repository).findOperatorOrder(OrderId.of("order-001"));
    }

    @Test
    void usesDefaultLimitWhenLimitIsOmitted() {
        List<OperatorOrderSummaryView> views = List.of(new OperatorOrderSummaryView(
                "order-001", "RECEIVED", Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-02T00:00:00Z"), false
        ));
        given(repository.findIncompleteOrders(any(), anyInt())).willReturn(views);

        OperatorOrderListResult result = service.listIncompleteOrders(null, null);

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(repository).findIncompleteOrders(null, 21);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void returnsEmptyOrderListWhenNoOrdersExist() {
        given(repository.findIncompleteOrders(any(), anyInt())).willReturn(List.of());

        OperatorOrderListResult result = service.listIncompleteOrders(null, null);

        assertThat(result.items()).isEmpty();
        assertThat(result.nextCursor()).isNull();
        verify(repository).findIncompleteOrders(null, 21);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void usesLimitPlusOneAndCreatesNextCursorWhenMoreResultsExist() {
        Instant createdAt = Instant.parse("2026-01-03T00:00:00Z");
        List<OperatorOrderSummaryView> views = List.of(
                new OperatorOrderSummaryView("order-001", "RECEIVED", createdAt, createdAt.plusSeconds(1), false),
                new OperatorOrderSummaryView("order-002", "RECEIVED", createdAt, createdAt.plusSeconds(1), true),
                new OperatorOrderSummaryView("order-003", "RECEIVED", createdAt, createdAt.plusSeconds(1), false)
        );
        given(repository.findIncompleteOrders(any(), anyInt())).willReturn(views);
        given(cursorCodec.encode(any())).willReturn("next-cursor");

        OperatorOrderListResult result = service.listIncompleteOrders(2, null);

        assertThat(result.items()).containsExactlyElementsOf(views.subList(0, 2));
        assertThat(result.nextCursor()).isEqualTo("next-cursor");
        verify(repository).findIncompleteOrders(null, 3);
        OperatorOrderSummaryView lastItem = result.items().getLast();
        verify(cursorCodec).encode(new OrderListCursor(lastItem.createdAt(), lastItem.orderId()));
    }

    @Test
    void returnsNullNextCursorWhenResultCountEqualsLimit() {
        Instant createdAt = Instant.parse("2026-01-03T00:00:00Z");
        List<OperatorOrderSummaryView> views = List.of(
                new OperatorOrderSummaryView("order-001", "RECEIVED", createdAt, createdAt, false),
                new OperatorOrderSummaryView("order-002", "RECEIVED", createdAt, createdAt, false)
        );
        given(repository.findIncompleteOrders(null, 3)).willReturn(views);

        OperatorOrderListResult result = service.listIncompleteOrders(2, null);

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(repository).findIncompleteOrders(null, 3);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void returnsNullNextCursorOnLastPageAndDecodesProvidedCursor() {
        OrderListCursor cursor = new OrderListCursor(Instant.parse("2026-01-03T00:00:00Z"), "order-003");
        List<OperatorOrderSummaryView> views = List.of(new OperatorOrderSummaryView(
                "order-004", "RECEIVED", Instant.parse("2026-01-04T00:00:00Z"),
                Instant.parse("2026-01-04T00:00:00Z"), false
        ));
        given(cursorCodec.decode("cursor")).willReturn(cursor);
        given(repository.findIncompleteOrders(any(), anyInt())).willReturn(views);

        OperatorOrderListResult result = service.listIncompleteOrders(2, "cursor");

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(cursorCodec).decode("cursor");
        verify(repository).findIncompleteOrders(cursor, 3);
        verify(cursorCodec, never()).encode(any());
    }

    @Test
    void rejectsLimitBelowMinimum() {
        assertThatThrownBy(() -> service.listIncompleteOrders(0, null))
                .isInstanceOf(InvalidOrderListLimitException.class)
                .hasMessage("limit must be between 1 and 100");

        verifyNoInteractions(repository, cursorCodec);
    }

    @Test
    void rejectsLimitAboveMaximum() {
        assertThatThrownBy(() -> service.listIncompleteOrders(101, null))
                .isInstanceOf(InvalidOrderListLimitException.class)
                .hasMessage("limit must be between 1 and 100");

        verifyNoInteractions(repository, cursorCodec);
    }
}
