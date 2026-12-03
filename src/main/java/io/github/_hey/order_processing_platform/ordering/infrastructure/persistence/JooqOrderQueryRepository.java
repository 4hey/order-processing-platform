package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static io.github._hey.order_processing_platform.ordering.infrastructure.persistence.jooq.tables.OrderLines.ORDER_LINES;
import static io.github._hey.order_processing_platform.ordering.infrastructure.persistence.jooq.tables.OrderInspectionViews.ORDER_INSPECTION_VIEWS;
import static io.github._hey.order_processing_platform.ordering.infrastructure.persistence.jooq.tables.Orders.ORDERS;
import static org.jooq.impl.DSL.multiset;
import static org.jooq.impl.DSL.select;
import static org.jooq.impl.DSL.selectOne;
import static org.jooq.impl.DSL.exists;
import static org.jooq.impl.DSL.inline;

import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.port.OrderQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderLineView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderListCursor;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

@Repository
public class JooqOrderQueryRepository implements OrderQueryRepository {

    private final DSLContext dsl;

    public JooqOrderQueryRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    @Override
    public Optional<CustomerOrderView> findCustomerOrder(CustomerId customerId, OrderId orderId) {
        var orderLines = multiset(
                select(ORDER_LINES.PRODUCT_ID, ORDER_LINES.QUANTITY)
                        .from(ORDER_LINES)
                        .where(ORDER_LINES.ORDER_ID.eq(ORDERS.ORDER_ID))
                        .orderBy(ORDER_LINES.LINE_NO.asc())
        ).as("order_lines");

        return dsl.select(ORDERS.ORDER_ID, ORDERS.PAYMENT_METHOD_ID, ORDERS.STATUS,
                        ORDERS.STATUS_CHANGED_AT, ORDERS.CANCELLATION_REASON, orderLines)
                .from(ORDERS)
                .where(ORDERS.CUSTOMER_ID.eq(customerId.value()).and(ORDERS.ORDER_ID.eq(orderId.value())))
                .fetchOptional(record -> new CustomerOrderView(
                        record.get(ORDERS.ORDER_ID), record.get(ORDERS.PAYMENT_METHOD_ID),
                        record.get(orderLines).map(line -> new OrderLineView(line.value1(), line.value2())),
                        record.get(ORDERS.STATUS), record.get(ORDERS.STATUS_CHANGED_AT).toInstant(),
                        record.get(ORDERS.CANCELLATION_REASON)
                ));
    }

    @Override
    public Optional<OperatorOrderView> findOperatorOrder(OrderId orderId) {
        var orderLines = multiset(select(ORDER_LINES.PRODUCT_ID, ORDER_LINES.QUANTITY)
                .from(ORDER_LINES).where(ORDER_LINES.ORDER_ID.eq(ORDERS.ORDER_ID))
                .orderBy(ORDER_LINES.LINE_NO.asc())).as("order_lines");
        var issues = multiset(select(
                ORDER_INSPECTION_VIEWS.ID, ORDER_INSPECTION_VIEWS.ISSUE_TYPE, ORDER_INSPECTION_VIEWS.ISSUE_REASON,
                ORDER_INSPECTION_VIEWS.EVENT_TYPE, ORDER_INSPECTION_VIEWS.OUTBOX_MESSAGE_ID,
                ORDER_INSPECTION_VIEWS.MESSAGE_ID, ORDER_INSPECTION_VIEWS.CONSUMER_NAME,
                ORDER_INSPECTION_VIEWS.PUBLISH_FAILURE_COUNT, ORDER_INSPECTION_VIEWS.LAST_ERROR,
                ORDER_INSPECTION_VIEWS.DETECTED_AT, ORDER_INSPECTION_VIEWS.SUGGESTED_ACTION)
                .from(ORDER_INSPECTION_VIEWS)
                .where(ORDER_INSPECTION_VIEWS.ORDER_ID.eq(ORDERS.ORDER_ID)
                        .and(ORDER_INSPECTION_VIEWS.RESOLVED.isFalse()))
                .orderBy(ORDER_INSPECTION_VIEWS.DETECTED_AT.asc(), ORDER_INSPECTION_VIEWS.ID.asc())).as("inspection_issues");
        return dsl.select(ORDERS.ORDER_ID, ORDERS.PAYMENT_METHOD_ID, ORDERS.STATUS, ORDERS.STATUS_CHANGED_AT,
                        ORDERS.CANCELLATION_REASON, orderLines, issues)
                .from(ORDERS).where(ORDERS.ORDER_ID.eq(orderId.value()))
                .fetchOptional(record -> new OperatorOrderView(
                        record.get(ORDERS.ORDER_ID), record.get(ORDERS.PAYMENT_METHOD_ID),
                        record.get(orderLines).map(line -> new OrderLineView(line.value1(), line.value2())),
                        record.get(ORDERS.STATUS), record.get(ORDERS.STATUS_CHANGED_AT).toInstant(),
                        record.get(ORDERS.CANCELLATION_REASON),
                        record.get(issues).map(issue -> new InspectionIssueView(
                                issue.value1(), issue.value2(), issue.value3(), issue.value4(), issue.value5(),
                                issue.value6(), issue.value7(), issue.value8(), issue.value9(), issue.value10().toInstant(),
                                issue.value11()))));
    }

    @Override
    public List<CustomerOrderSummaryView> findCustomerOrders(
            CustomerId customerId,
            OrderListCursor cursor,
            int fetchLimit
    ) {
        var condition = ORDERS.CUSTOMER_ID.eq(customerId.value());
        if (cursor != null) {
            condition = condition.and(
                    ORDERS.CREATED_AT.lt(cursor.createdAt().atOffset(ZoneOffset.UTC))
                            .or(ORDERS.CREATED_AT.eq(cursor.createdAt().atOffset(ZoneOffset.UTC)).and(ORDERS.ORDER_ID.lt(cursor.orderId())))
            );
        }
        return dsl.select(ORDERS.ORDER_ID, ORDERS.STATUS, ORDERS.CREATED_AT, ORDERS.STATUS_CHANGED_AT)
                .from(ORDERS)
                .where(condition)
                .orderBy(ORDERS.CREATED_AT.desc(), ORDERS.ORDER_ID.desc())
                .limit(fetchLimit)
                .fetch(record -> new CustomerOrderSummaryView(
                        record.get(ORDERS.ORDER_ID), record.get(ORDERS.STATUS),
                        record.get(ORDERS.CREATED_AT).toInstant(), record.get(ORDERS.STATUS_CHANGED_AT).toInstant()
                ));
    }

    @Override
    public List<OperatorOrderSummaryView> findIncompleteOrders(OrderListCursor cursor, int fetchLimit) {
        var condition = ORDERS.STATUS.in(
                inline("RECEIVED"), inline("AWAITING_INVENTORY_RESERVATION"), inline("AWAITING_PAYMENT_CONFIRMATION"));
        if (cursor != null) {
            condition = condition.and(ORDERS.CREATED_AT.gt(cursor.createdAt().atOffset(ZoneOffset.UTC))
                    .or(ORDERS.CREATED_AT.eq(cursor.createdAt().atOffset(ZoneOffset.UTC))
                            .and(ORDERS.ORDER_ID.gt(cursor.orderId()))));
        }
        var hasUnresolvedIssue = exists(selectOne().from(ORDER_INSPECTION_VIEWS)
                .where(ORDER_INSPECTION_VIEWS.ORDER_ID.eq(ORDERS.ORDER_ID)
                        .and(ORDER_INSPECTION_VIEWS.RESOLVED.isFalse()))).as("has_unresolved_issue");
        return dsl.select(ORDERS.ORDER_ID, ORDERS.STATUS, ORDERS.CREATED_AT, ORDERS.STATUS_CHANGED_AT, hasUnresolvedIssue)
                .from(ORDERS).where(condition).orderBy(ORDERS.CREATED_AT.asc(), ORDERS.ORDER_ID.asc()).limit(fetchLimit)
                .fetch(record -> new OperatorOrderSummaryView(record.get(ORDERS.ORDER_ID), record.get(ORDERS.STATUS),
                        record.get(ORDERS.CREATED_AT).toInstant(), record.get(ORDERS.STATUS_CHANGED_AT).toInstant(),
                        record.get(hasUnresolvedIssue)));
    }
}
