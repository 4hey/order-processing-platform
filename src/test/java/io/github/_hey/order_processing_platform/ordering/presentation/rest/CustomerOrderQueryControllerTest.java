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

import io.github._hey.order_processing_platform.ordering.application.exception.OrderNotFoundException;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.query.OrderLineView;
import io.github._hey.order_processing_platform.ordering.application.service.CustomerOrderQueryService;

@WebMvcTest(CustomerOrderQueryController.class)
class CustomerOrderQueryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerOrderQueryService customerOrderQueryService;

    @Test
    void returnsCustomerOrderAndOmitsCancellationReasonUnlessCancelled() throws Exception {
        given(customerOrderQueryService.getOrder(any(), any())).willReturn(new CustomerOrderView(
                "00000000-0000-0000-0000-0000000000ab", "payment-001", List.of(new OrderLineView("product-001", 2)),
                "CONFIRMED", Instant.parse("2026-01-01T00:00:00Z"), "PAYMENT_FAILED"
        ));

        mockMvc.perform(get("/customers/customer-001/orders/00000000-0000-0000-0000-0000000000AB"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("00000000-0000-0000-0000-0000000000ab"))
                .andExpect(jsonPath("$.paymentMethodId").value("payment-001"))
                .andExpect(jsonPath("$.orderLines.length()").value(1))
                .andExpect(jsonPath("$.orderLines[0].productId").value("product-001"))
                .andExpect(jsonPath("$.orderLines[0].quantity").value(2))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.statusChangedAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.cancellationReason").doesNotExist());

        verify(customerOrderQueryService).getOrder(
                "customer-001", "00000000-0000-0000-0000-0000000000ab"
        );
    }

    @Test
    void returnsCancellationReasonForCancelledOrder() throws Exception {
        given(customerOrderQueryService.getOrder(any(), any())).willReturn(new CustomerOrderView(
                "00000000-0000-0000-0000-000000000002", "payment-002", List.of(new OrderLineView("product-002", 1)),
                "CANCELLED", Instant.parse("2026-01-02T00:00:00Z"), "PAYMENT_FAILED"
        ));

        mockMvc.perform(get("/customers/customer-001/orders/00000000-0000-0000-0000-000000000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("00000000-0000-0000-0000-000000000002"))
                .andExpect(jsonPath("$.paymentMethodId").value("payment-002"))
                .andExpect(jsonPath("$.orderLines.length()").value(1))
                .andExpect(jsonPath("$.orderLines[0].productId").value("product-002"))
                .andExpect(jsonPath("$.orderLines[0].quantity").value(1))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.statusChangedAt").value("2026-01-02T00:00:00Z"))
                .andExpect(jsonPath("$.cancellationReason").value("PAYMENT_FAILED"));

        verify(customerOrderQueryService).getOrder(
                "customer-001", "00000000-0000-0000-0000-000000000002"
        );
    }

    @Test
    void returnsOrderNotFoundProblemDetails() throws Exception {
        given(customerOrderQueryService.getOrder(any(), any())).willThrow(new OrderNotFoundException());

        mockMvc.perform(get("/customers/customer-001/orders/00000000-0000-0000-0000-000000000001"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/order-not-found"));

        verify(customerOrderQueryService).getOrder(
                "customer-001", "00000000-0000-0000-0000-000000000001"
        );
    }

    @Test
    void returnsValidationProblemForOrderIdThatIsNotUuid() throws Exception {
        mockMvc.perform(get("/customers/customer-001/orders/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("orderId must be a valid UUID"));

        verifyNoInteractions(customerOrderQueryService);
    }

    @Test
    void returnsValidationProblemForOrderIdThatIsNotCanonicalUuid() throws Exception {
        mockMvc.perform(get("/customers/customer-001/orders/1-1-1-1-1"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("orderId must be a valid UUID"));

        verifyNoInteractions(customerOrderQueryService);
    }

    @Test
    void returnsValidationProblemForBlankCustomerId() throws Exception {
        mockMvc.perform(get("/customers/{customerId}/orders/{orderId}", " ", "00000000-0000-0000-0000-000000000001"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("customerId is required"));

        verifyNoInteractions(customerOrderQueryService);
    }

    @Test
    void returnsCustomerOrderList() throws Exception {
        given(customerOrderQueryService.listOrders(any(), any(), any())).willReturn(
                new CustomerOrderListResult(
                        List.of(new CustomerOrderSummaryView("order-001", "CANCELLED", Instant.parse("2026-01-01T00:00:00Z"),
                                Instant.parse("2026-01-01T00:00:00Z"))),
                        null
                )
        );

        mockMvc.perform(get("/customers/customer-001/orders")
                        .param("limit", "10")
                        .param("cursor", "cursor-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value("order-001"))
                .andExpect(jsonPath("$.items[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.items[0].statusChangedAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        verify(customerOrderQueryService).listOrders("customer-001", 10, "cursor-001");
    }

    @Test
    void returnsValidationProblemForBlankCustomerIdWhenListingOrders() throws Exception {
        mockMvc.perform(get("/customers/{customerId}/orders", " "))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("customerId is required"));

        verifyNoInteractions(customerOrderQueryService);
    }

    @Test
    void acceptsLimitAtMinimum() throws Exception {
        given(customerOrderQueryService.listOrders(any(), any(), any()))
                .willReturn(new CustomerOrderListResult(List.of(), null));

        mockMvc.perform(get("/customers/customer-001/orders").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        verify(customerOrderQueryService).listOrders("customer-001", 1, null);
    }

    @Test
    void acceptsLimitAtMaximum() throws Exception {
        given(customerOrderQueryService.listOrders(any(), any(), any()))
                .willReturn(new CustomerOrderListResult(List.of(), null));

        mockMvc.perform(get("/customers/customer-001/orders").param("limit", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").isEmpty());

        verify(customerOrderQueryService).listOrders("customer-001", 100, null);
    }

    @Test
    void returnsValidationProblemForLimitAboveMaximum() throws Exception {
        mockMvc.perform(get("/customers/customer-001/orders").param("limit", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("limit must be between 1 and 100"));

        verifyNoInteractions(customerOrderQueryService);
    }

    @Test
    void returnsValidationProblemForLimitBelowMinimum() throws Exception {
        mockMvc.perform(get("/customers/customer-001/orders").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("limit must be between 1 and 100"));

        verifyNoInteractions(customerOrderQueryService);
    }

    @Test
    void returnsValidationProblemForNonIntegerLimit() throws Exception {
        mockMvc.perform(get("/customers/customer-001/orders").param("limit", "not-an-integer"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value("limit must be an integer"));

        verifyNoInteractions(customerOrderQueryService);
    }
}
