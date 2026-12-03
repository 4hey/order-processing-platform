package io.github._hey.order_processing_platform.ordering.application.query;

import java.time.Instant;

public record InspectionIssueView(
        String id, String issueType, String issueReason, String eventType, String outboxMessageId,
        String messageId, String consumerName, Integer publishFailureCount, String lastError,
        Instant detectedAt, String suggestedAction
) {
}
