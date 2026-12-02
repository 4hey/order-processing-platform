package io.github._hey.order_processing_platform.ordering.presentation.rest;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.application.service.OperatorOrderQueryService;

@RestController
@Validated
@RequestMapping("/operator/orders")
public class OperatorOrderQueryController {

    private final OperatorOrderQueryService operatorOrderQueryService;

    public OperatorOrderQueryController(OperatorOrderQueryService operatorOrderQueryService) {
        this.operatorOrderQueryService = operatorOrderQueryService;
    }

    @GetMapping(value = "/{orderId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OperatorOrderResponse> getOrder(@PathVariable String orderId) {
        String normalizedOrderId = OrderIdPathNormalizer.normalize(orderId);
        return ResponseEntity.ok(toResponse(operatorOrderQueryService.getOrder(normalizedOrderId)));
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OperatorOrderListResponse> listOrders(
            @RequestParam(required = false) @Min(value = 1, message = "limit must be between 1 and 100")
            @Max(value = 100, message = "limit must be between 1 and 100") Integer limit,
            @RequestParam(required = false) String cursor) {
        return ResponseEntity.ok(toResponse(operatorOrderQueryService.listIncompleteOrders(limit, cursor)));
    }

    private static OperatorOrderResponse toResponse(OperatorOrderView view) {
        return new OperatorOrderResponse(
                view.orderId(),
                view.paymentMethodId(),
                view.orderLines().stream()
                        .map(line -> new OperatorOrderResponse.OrderLineResponse(line.productId(), line.quantity()))
                        .toList(),
                view.status(),
                view.statusChangedAt(),
                "CANCELLED".equals(view.status()) ? view.cancellationReason() : null,
                view.inspectionIssues().stream()
                        .map(issue -> new OperatorOrderResponse.InspectionIssueResponse(
                                issue.id(),
                                issue.issueType(),
                                issue.issueReason(),
                                issue.eventType(),
                                issue.outboxMessageId(),
                                issue.messageId(),
                                issue.consumerName(),
                                issue.publishFailureCount(),
                                issue.lastError(),
                                issue.detectedAt(),
                                issue.suggestedAction()
                        ))
                        .toList()
        );
    }

    private static OperatorOrderListResponse toResponse(OperatorOrderListResult result) {
        return new OperatorOrderListResponse(
                result.items().stream().map(item -> new OperatorOrderListResponse.OperatorOrderSummaryResponse(
                        item.orderId(), item.status(), item.createdAt(), item.statusChangedAt(), item.hasUnresolvedIssue()
                )).toList(),
                result.nextCursor()
        );
    }

}
