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

import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;
import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListLimitException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderCursorCodec;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

class CustomerOrderQueryServiceTest {

    private final OrderQueryRepository repository = Mockito.mock(OrderQueryRepository.class);
    private final CustomerOrderCursorCodec cursorCodec = Mockito.mock(CustomerOrderCursorCodec.class);
    private final CustomerOrderQueryService service = new CustomerOrderQueryService(repository, cursorCodec);

    @Test
    void returnsCustomerOrderDetail() {
        CustomerOrderView view = new CustomerOrderView("order-001", "payment-001", List.of(),
                "CONFIRMED", Instant.parse("2026-01-01T00:00:00Z"), null);
        given(repository.findCustomerOrder(any(), any())).willReturn(Optional.of(view));

        assertThat(service.getOrder("customer-001", "order-001")).isEqualTo(view);

        verify(repository).findCustomerOrder(CustomerId.of("customer-001"), OrderId.of("order-001"));
    }

    @Test
    void throwsNotFoundWhenCustomerOrderDoesNotExist() {
        given(repository.findCustomerOrder(any(), any())).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getOrder("customer-001", "order-001"))
                .isInstanceOf(OrderNotFoundException.class);

        verify(repository).findCustomerOrder(CustomerId.of("customer-001"), OrderId.of("order-001"));
    }

    @Test
    void usesDefaultLimitWhenLimitIsOmitted() {
        List<CustomerOrderSummaryView> views = List.of(new CustomerOrderSummaryView(
                "order-001", "CONFIRMED", Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-01-02T00:00:00Z")
        ));
        given(repository.findCustomerOrders(any(), any(), anyInt()))
                .willReturn(views);

        var result = service.listOrders("customer-001", null, null);

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(repository).findCustomerOrders(CustomerId.of("customer-001"), null, 21);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void returnsEmptyOrderListWhenNoOrdersExist() {
        given(repository.findCustomerOrders(any(), any(), anyInt()))
                .willReturn(List.of());

        var result = service.listOrders("customer-001", null, null);

        assertThat(result.items()).isEmpty();
        assertThat(result.nextCursor()).isNull();
        verify(repository).findCustomerOrders(CustomerId.of("customer-001"), null, 21);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void usesLimitPlusOneAndCreatesNextCursorWhenMoreResultsExist() {
        Instant createdAt = Instant.parse("2026-01-03T00:00:00Z");
        List<CustomerOrderSummaryView> views = List.of(
                new CustomerOrderSummaryView("order-003", "CONFIRMED", createdAt, createdAt.plusSeconds(1)),
                new CustomerOrderSummaryView("order-002", "CONFIRMED", createdAt, createdAt.plusSeconds(1)),
                new CustomerOrderSummaryView("order-001", "CONFIRMED", createdAt, createdAt.plusSeconds(1))
        );
        given(repository.findCustomerOrders(any(), any(), anyInt())).willReturn(views);
        given(cursorCodec.encode(any())).willReturn("next-cursor");

        var result = service.listOrders("customer-001", 2, null);

        assertThat(result.items()).containsExactlyElementsOf(views.subList(0, 2));
        assertThat(result.nextCursor()).isEqualTo("next-cursor");
        verify(repository).findCustomerOrders(CustomerId.of("customer-001"), null, 3);
        CustomerOrderSummaryView lastItem = result.items().getLast();
        verify(cursorCodec).encode(new OrderListCursor(lastItem.createdAt(), lastItem.orderId()));
    }

    @Test
    void returnsNullNextCursorWhenResultCountEqualsLimit() {
        Instant createdAt = Instant.parse("2026-01-03T00:00:00Z");
        List<CustomerOrderSummaryView> views = List.of(
                new CustomerOrderSummaryView("order-002", "CONFIRMED", createdAt, createdAt),
                new CustomerOrderSummaryView("order-001", "CONFIRMED", createdAt, createdAt)
        );
        given(repository.findCustomerOrders(CustomerId.of("customer-001"), null, 3)).willReturn(views);

        var result = service.listOrders("customer-001", 2, null);

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(repository).findCustomerOrders(CustomerId.of("customer-001"), null, 3);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void returnsNullNextCursorOnLastPageAndDecodesProvidedCursor() {
        OrderListCursor cursor = new OrderListCursor(Instant.parse("2026-01-03T00:00:00Z"), "order-003");
        List<CustomerOrderSummaryView> views = List.of(new CustomerOrderSummaryView(
                "order-002", "CONFIRMED", Instant.parse("2026-01-02T00:00:00Z"),
                Instant.parse("2026-01-03T00:00:00Z")
        ));
        given(cursorCodec.decode("cursor")).willReturn(cursor);
        given(repository.findCustomerOrders(any(), any(), anyInt())).willReturn(views);

        var result = service.listOrders("customer-001", 2, "cursor");

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(cursorCodec).decode("cursor");
        verify(repository).findCustomerOrders(CustomerId.of("customer-001"), cursor, 3);
        verify(cursorCodec, never()).encode(any());
    }

    @Test
    void rejectsLimitBelowMinimum() {
        assertThatThrownBy(() -> service.listOrders("customer-001", 0, null))
                .isInstanceOf(InvalidOrderListLimitException.class)
                .hasMessage("limit must be between 1 and 100");

        verifyNoInteractions(repository, cursorCodec);
    }

    @Test
    void rejectsLimitAboveMaximum() {
        assertThatThrownBy(() -> service.listOrders("customer-001", 101, null))
                .isInstanceOf(InvalidOrderListLimitException.class)
                .hasMessage("limit must be between 1 and 100");

        verifyNoInteractions(repository, cursorCodec);
    }
}
