package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

@SpringBootTest
@Testcontainers
class JooqCustomerOrderQueryRepositoryIntegrationTest {

    private static final Instant JAN_1 = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant JAN_2 = Instant.parse("2026-01-02T00:00:00Z");
    private static final Instant JAN_3 = Instant.parse("2026-01-03T00:00:00Z");

    @Container
    @ServiceConnection
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("postgres:16-alpine")
    );

    @Autowired
    private OrderQueryRepository orderQueryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void deleteRows() {
        jdbcTemplate.update("DELETE FROM order_lines");
        jdbcTemplate.update("DELETE FROM orders");
    }

    @Test
    void findsOnlyTheSpecifiedCustomersOrderAndMapsOrderedLinesWithMultiset() {
        insertOrder("order-001", "customer-001", "CANCELLED", JAN_1, JAN_2, "PAYMENT_FAILED");
        insertLine("order-001", 2, "product-002", 1);
        insertLine("order-001", 1, "product-001", 2);
        insertOrder("order-002", "customer-002", "CONFIRMED", JAN_1, JAN_2, null);

        CustomerOrderView order = orderQueryRepository.findCustomerOrder(
                CustomerId.of("customer-001"), OrderId.of("order-001")
        ).orElseThrow();

        assertThat(order.orderId()).isEqualTo("order-001");
        assertThat(order.paymentMethodId()).isEqualTo("payment-method-001");
        assertThat(order.status()).isEqualTo("CANCELLED");
        assertThat(order.statusChangedAt()).isEqualTo(JAN_2);
        assertThat(order.cancellationReason()).isEqualTo("PAYMENT_FAILED");
        assertThat(order.orderLines()).extracting(line -> line.productId())
                .containsExactly("product-001", "product-002");
        assertThat(order.orderLines()).extracting(line -> line.quantity())
                .containsExactly(2, 1);
        assertThat(orderQueryRepository.findCustomerOrder(CustomerId.of("customer-002"), OrderId.of("order-001")))
                .isEmpty();
    }

    @Test
    void returnsEmptyWhenSpecifiedOrderDoesNotExist() {
        insertOrder("order-001", "customer-001", "CONFIRMED", JAN_1, JAN_2, null);

        assertThat(orderQueryRepository.findCustomerOrder(
                CustomerId.of("customer-001"), OrderId.of("order-999")
        )).isEmpty();
    }

    @Test
    void listsEveryStatusInCreatedAtAndOrderIdDescendingOrder() {
        insertOrder("order-a", "customer-001", "RECEIVED", JAN_1, JAN_1, null);
        insertOrder("order-b", "customer-001", "AWAITING_INVENTORY_RESERVATION", JAN_2, JAN_2, null);
        insertOrder("order-c", "customer-001", "AWAITING_PAYMENT_CONFIRMATION", JAN_3, JAN_3, null);
        insertOrder("order-d", "customer-001", "CONFIRMED", JAN_3, JAN_3, null);
        insertOrder("order-e", "customer-001", "CANCELLED", JAN_3, JAN_3, "INVENTORY_SHORTAGE");
        insertOrder("other-customer", "customer-002", "CONFIRMED", JAN_3, JAN_3, null);

        List<CustomerOrderSummaryView> orders = orderQueryRepository.findCustomerOrders(
                CustomerId.of("customer-001"), null, 10
        );

        assertThat(orders)
                .extracting(
                        CustomerOrderSummaryView::orderId,
                        CustomerOrderSummaryView::status,
                        CustomerOrderSummaryView::createdAt,
                        CustomerOrderSummaryView::statusChangedAt
                )
                .containsExactly(
                        tuple("order-e", "CANCELLED", JAN_3, JAN_3),
                        tuple("order-d", "CONFIRMED", JAN_3, JAN_3),
                        tuple("order-c", "AWAITING_PAYMENT_CONFIRMATION", JAN_3, JAN_3),
                        tuple("order-b", "AWAITING_INVENTORY_RESERVATION", JAN_2, JAN_2),
                        tuple("order-a", "RECEIVED", JAN_1, JAN_1)
                );
    }

    @Test
    void fetchesRecordsStrictlyAfterTheCustomerCursorWithoutOverlapOrGaps() {
        insertOrder("order-005", "customer-001", "CONFIRMED", JAN_3, JAN_3, null);
        insertOrder("order-004", "customer-001", "CONFIRMED", JAN_3, JAN_3, null);
        insertOrder("order-003", "customer-001", "CONFIRMED", JAN_2, JAN_2, null);
        insertOrder("order-002", "customer-001", "CONFIRMED", JAN_2, JAN_2, null);
        insertOrder("order-001", "customer-001", "CONFIRMED", JAN_1, JAN_1, null);

        List<CustomerOrderSummaryView> firstPage = orderQueryRepository.findCustomerOrders(
                CustomerId.of("customer-001"), null, 2
        );
        List<CustomerOrderSummaryView> secondPage = orderQueryRepository.findCustomerOrders(
                CustomerId.of("customer-001"),
                new OrderListCursor(firstPage.getLast().createdAt(), firstPage.getLast().orderId()), 2
        );
        List<CustomerOrderSummaryView> finalPage = orderQueryRepository.findCustomerOrders(
                CustomerId.of("customer-001"),
                new OrderListCursor(secondPage.getLast().createdAt(), secondPage.getLast().orderId()), 2
        );

        assertThat(firstPage).extracting(CustomerOrderSummaryView::orderId)
                .containsExactly("order-005", "order-004");
        assertThat(secondPage).extracting(CustomerOrderSummaryView::orderId)
                .containsExactly("order-003", "order-002");
        assertThat(finalPage).extracting(CustomerOrderSummaryView::orderId).containsExactly("order-001");
    }

    private void insertOrder(
            String orderId,
            String customerId,
            String status,
            Instant createdAt,
            Instant statusChangedAt,
            String cancellationReason
    ) {
        boolean cancelled = "CANCELLED".equals(status);
        boolean confirmed = "CONFIRMED".equals(status);
        jdbcTemplate.update(
                """
                        INSERT INTO orders (
                            order_id, customer_id, payment_method_id, status, cancellation_reason,
                            created_at, status_changed_at, confirmed_at, cancelled_at, version
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                orderId, customerId, "payment-method-001", status, cancellationReason,
                createdAt.atOffset(ZoneOffset.UTC), statusChangedAt.atOffset(ZoneOffset.UTC),
                confirmed ? statusChangedAt.atOffset(ZoneOffset.UTC) : null,
                cancelled ? statusChangedAt.atOffset(ZoneOffset.UTC) : null,
                0L
        );
    }

    private void insertLine(String orderId, int lineNo, String productId, int quantity) {
        jdbcTemplate.update(
                "INSERT INTO order_lines (order_id, line_no, product_id, quantity) VALUES (?, ?, ?, ?)",
                orderId, lineNo, productId, quantity
        );
    }
}
