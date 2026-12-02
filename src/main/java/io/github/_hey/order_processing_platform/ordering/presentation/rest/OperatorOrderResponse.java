package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OperatorOrderResponse(
        String orderId, String paymentMethodId, List<OrderLineResponse> orderLines, String status,
        Instant statusChangedAt, String cancellationReason, List<InspectionIssueResponse> inspectionIssues
) {

    public record OrderLineResponse(String productId, int quantity) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record InspectionIssueResponse(
            String id, String issueType, String issueReason, String eventType, String outboxMessageId,
            String messageId, String consumerName, Integer publishFailureCount, String lastError,
            Instant detectedAt, String suggestedAction
    ) {
    }
}
