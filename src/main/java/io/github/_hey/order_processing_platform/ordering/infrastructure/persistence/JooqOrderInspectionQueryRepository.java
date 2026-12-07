package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static io.github._hey.order_processing_platform.ordering.infrastructure.persistence.jooq.tables.OrderInspectionViews.ORDER_INSPECTION_VIEWS;
import static org.jooq.impl.DSL.inline;

import java.time.ZoneOffset;
import java.util.List;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionListCursor;

@Repository
public class JooqOrderInspectionQueryRepository implements OrderInspectionQueryRepository {

    private final DSLContext dsl;

    public JooqOrderInspectionQueryRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    @Override
    public List<InspectionIssueSummaryView> findUnresolvedIssues(InspectionListCursor cursor, int fetchLimit) {
        var condition = ORDER_INSPECTION_VIEWS.RESOLVED.eq(inline(false));
        if (cursor != null) {
            var detectedAt = cursor.detectedAt().atOffset(ZoneOffset.UTC);
            condition = condition.and(ORDER_INSPECTION_VIEWS.DETECTED_AT.gt(detectedAt)
                    .or(ORDER_INSPECTION_VIEWS.DETECTED_AT.eq(detectedAt).and(ORDER_INSPECTION_VIEWS.ID.gt(cursor.id()))));
        }

        return dsl.select(ORDER_INSPECTION_VIEWS.ID, ORDER_INSPECTION_VIEWS.ORDER_ID, ORDER_INSPECTION_VIEWS.ORDER_STATUS,
                        ORDER_INSPECTION_VIEWS.ISSUE_TYPE, ORDER_INSPECTION_VIEWS.ISSUE_REASON, ORDER_INSPECTION_VIEWS.DETECTED_AT)
                .from(ORDER_INSPECTION_VIEWS)
                .where(condition)
                .orderBy(ORDER_INSPECTION_VIEWS.DETECTED_AT.asc(), ORDER_INSPECTION_VIEWS.ID.asc())
                .limit(fetchLimit)
                .fetch(record -> new InspectionIssueSummaryView(
                        record.get(ORDER_INSPECTION_VIEWS.ID), record.get(ORDER_INSPECTION_VIEWS.ORDER_ID), record.get(ORDER_INSPECTION_VIEWS.ORDER_STATUS),
                        record.get(ORDER_INSPECTION_VIEWS.ISSUE_TYPE), record.get(ORDER_INSPECTION_VIEWS.ISSUE_REASON),
                        record.get(ORDER_INSPECTION_VIEWS.DETECTED_AT).toInstant()
                ));
    }
}
