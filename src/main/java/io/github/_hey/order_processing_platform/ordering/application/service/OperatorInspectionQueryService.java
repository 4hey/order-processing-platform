package io.github._hey.order_processing_platform.ordering.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListLimitException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueListResult;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionListCursor;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorInspectionCursorCodec;

@Service
@Transactional(readOnly = true)
public class OperatorInspectionQueryService {

    private static final int DEFAULT_LIMIT = 20;

    private final OrderInspectionQueryRepository orderInspectionQueryRepository;
    private final OperatorInspectionCursorCodec cursorCodec;

    public OperatorInspectionQueryService(
            OrderInspectionQueryRepository orderInspectionQueryRepository,
            OperatorInspectionCursorCodec cursorCodec
    ) {
        this.orderInspectionQueryRepository = orderInspectionQueryRepository;
        this.cursorCodec = cursorCodec;
    }

    public InspectionIssueListResult listUnresolvedInspections(Integer limit, String encodedCursor) {
        int pageSize = limit == null ? DEFAULT_LIMIT : limit;
        if (pageSize < 1 || pageSize > 100) {
            throw new InvalidInspectionListLimitException();
        }

        InspectionListCursor cursor = encodedCursor == null ? null : cursorCodec.decode(encodedCursor);
        List<InspectionIssueSummaryView> fetched = orderInspectionQueryRepository.findUnresolvedIssues(cursor, pageSize + 1);
        boolean hasNext = fetched.size() > pageSize;
        List<InspectionIssueSummaryView> items = hasNext ? fetched.subList(0, pageSize) : fetched;
        String nextCursor = hasNext
                ? cursorCodec.encode(new InspectionListCursor(items.getLast().detectedAt(), items.getLast().id()))
                : null;
        return new InspectionIssueListResult(List.copyOf(items), nextCursor);
    }
}
