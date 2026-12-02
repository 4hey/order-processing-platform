package io.github._hey.order_processing_platform.ordering.presentation.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderLineView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorOrderView;
import io.github._hey.order_processing_platform.ordering.application.service.OperatorOrderQueryService;

@WebMvcTest(OperatorOrderQueryController.class)
class OperatorOrderQueryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OperatorOrderQueryService operatorOrderQueryService;

    @Test
    void returnsOperatorOrderAndOmitsCancellationReasonUnlessCancelled() throws Exception {
        given(operatorOrderQueryService.getOrder(any())).willReturn(new OperatorOrderView(
                "00000000-0000-0000-0000-0000000000ab", "payment", List.of(new OrderLineView("product-001", 2)),
                "CONFIRMED", Instant.parse("2026-01-01T00:00:00Z"), "PAYMENT_FAILED", List.of()
        ));

        mockMvc.perform(get("/operator/orders/00000000-0000-0000-0000-0000000000AB"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("00000000-0000-0000-0000-0000000000ab"))
                .andExpect(jsonPath("$.paymentMethodId").value("payment"))
                .andExpect(jsonPath("$.orderLines.length()").value(1))
                .andExpect(jsonPath("$.orderLines[0].productId").value("product-001"))
                .andExpect(jsonPath("$.orderLines[0].quantity").value(2))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.statusChangedAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.cancellationReason").doesNotExist())
                .andExpect(jsonPath("$.inspectionIssues").isEmpty());
        verify(operatorOrderQueryService).getOrder("00000000-0000-0000-0000-0000000000ab");
    }

    @Test
    void returnsCancellationReasonForCancelledOrder() throws Exception {
        given(operatorOrderQueryService.getOrder(any())).willReturn(new OperatorOrderView(
                "00000000-0000-0000-0000-000000000002", "payment-002", List.of(), "CANCELLED", Instant.parse("2026-01-02T00:00:00Z"),
                "PAYMENT_FAILED", List.of()
        ));

        mockMvc.perform(get("/operator/orders/00000000-0000-0000-0000-000000000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellationReason").value("PAYMENT_FAILED"))
                .andExpect(jsonPath("$.inspectionIssues").isEmpty());

        verify(operatorOrderQueryService).getOrder("00000000-0000-0000-0000-000000000002");
    }

    @Test
    void returnsUnresolvedInspectionIssuesAndOmitsTheirNullAttributes() throws Exception {
        given(operatorOrderQueryService.getOrder(any())).willReturn(new OperatorOrderView(
                "00000000-0000-0000-0000-000000000003", "payment-003", List.of(), "RECEIVED", Instant.parse("2026-01-03T00:00:00Z"),
                null, List.of(new InspectionIssueView(
                        "issue-001", "OUTBOX_PUBLISH_FAILED", "publish failed", "OrderReceived", "outbox-001",
                        null, null, 3, "connection refused", Instant.parse("2026-01-03T00:00:00Z"),
                        "Check RabbitMQ availability and OutboxPublisher logs"
                ))
        ));

        mockMvc.perform(get("/operator/orders/00000000-0000-0000-0000-000000000003"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspectionIssues.length()").value(1))
                .andExpect(jsonPath("$.inspectionIssues[0].id").value("issue-001"))
                .andExpect(jsonPath("$.inspectionIssues[0].issueType").value("OUTBOX_PUBLISH_FAILED"))
                .andExpect(jsonPath("$.inspectionIssues[0].issueReason").value("publish failed"))
                .andExpect(jsonPath("$.inspectionIssues[0].eventType").value("OrderReceived"))
                .andExpect(jsonPath("$.inspectionIssues[0].outboxMessageId").value("outbox-001"))
                .andExpect(jsonPath("$.inspectionIssues[0].publishFailureCount").value(3))
                .andExpect(jsonPath("$.inspectionIssues[0].lastError").value("connection refused"))
                .andExpect(jsonPath("$.inspectionIssues[0].detectedAt").value("2026-01-03T00:00:00Z"))
                .andExpect(jsonPath("$.inspectionIssues[0].suggestedAction")
                        .value("Check RabbitMQ availability and OutboxPublisher logs"))
                .andExpect(jsonPath("$.inspectionIssues[0].messageId").doesNotExist())
                .andExpect(jsonPath("$.inspectionIssues[0].consumerName").doesNotExist());
    }

    @Test
    void returnsOrderNotFoundProblemDetails() throws Exception {
        given(operatorOrderQueryService.getOrder(any())).willThrow(new OrderNotFoundException());

        mockMvc.perform(get("/operator/orders/00000000-0000-0000-0000-000000000001"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/order-not-found"))
                .andExpect(jsonPath("$.title").value("Order not found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("The specified order was not found."));
    }

    @Test
    void returnsValidationProblemForOrderIdThatIsNotUuid() throws Exception {
        mockMvc.perform(get("/operator/orders/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("orderId must be a valid UUID"));

        verifyNoInteractions(operatorOrderQueryService);
    }

    @Test
    void returnsValidationProblemForOrderIdThatIsNotCanonicalUuid() throws Exception {
        mockMvc.perform(get("/operator/orders/1-1-1-1-1"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("orderId must be a valid UUID"));

        verifyNoInteractions(operatorOrderQueryService);
    }

    @Test
    void listsIncompleteOrders() throws Exception {
        given(operatorOrderQueryService.listIncompleteOrders(1, "cursor-001")).willReturn(new OperatorOrderListResult(List.of(
                new OperatorOrderSummaryView(
                        "order-1", "RECEIVED", Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-01-02T00:00:00Z"), true
                )), "next-cursor-001"));

        mockMvc.perform(get("/operator/orders").param("limit", "1").param("cursor", "cursor-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value("order-1"))
                .andExpect(jsonPath("$.items[0].status").value("RECEIVED"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.items[0].statusChangedAt").value("2026-01-02T00:00:00Z"))
                .andExpect(jsonPath("$.items[0].hasUnresolvedIssue").value(true))
                .andExpect(jsonPath("$.nextCursor").value("next-cursor-001"));

        verify(operatorOrderQueryService).listIncompleteOrders(1, "cursor-001");
    }

    @Test
    void returnsValidationProblemForInvalidCursor() throws Exception {
        given(operatorOrderQueryService.listIncompleteOrders(null, "invalid-cursor"))
                .willThrow(new InvalidOrderListCursorException());

        mockMvc.perform(get("/operator/orders").param("cursor", "invalid-cursor"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1));

        verify(operatorOrderQueryService).listIncompleteOrders(null, "invalid-cursor");
    }

    @Test
    void acceptsLimitAtMinimum() throws Exception {
        given(operatorOrderQueryService.listIncompleteOrders(1, null))
                .willReturn(new OperatorOrderListResult(List.of(), null));

        mockMvc.perform(get("/operator/orders").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        verify(operatorOrderQueryService).listIncompleteOrders(1, null);
    }

    @Test
    void acceptsLimitAtMaximum() throws Exception {
        given(operatorOrderQueryService.listIncompleteOrders(100, null))
                .willReturn(new OperatorOrderListResult(List.of(), null));

        mockMvc.perform(get("/operator/orders").param("limit", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        verify(operatorOrderQueryService).listIncompleteOrders(100, null);
    }

    @Test
    void returnsValidationProblemForLimitBelowMinimum() throws Exception {
        mockMvc.perform(get("/operator/orders").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("limit must be between 1 and 100"));

        verifyNoInteractions(operatorOrderQueryService);
    }

    @Test
    void returnsValidationProblemForLimitAboveMaximum() throws Exception {
        mockMvc.perform(get("/operator/orders").param("limit", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("limit must be between 1 and 100"));

        verifyNoInteractions(operatorOrderQueryService);
    }

    @Test
    void returnsValidationProblemForNonIntegerLimit() throws Exception {
        mockMvc.perform(get("/operator/orders").param("limit", "not-an-integer"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("limit must be an integer"));

        verifyNoInteractions(operatorOrderQueryService);
    }
}
