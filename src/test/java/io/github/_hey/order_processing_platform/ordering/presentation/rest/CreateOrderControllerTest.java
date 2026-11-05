package io.github._hey.order_processing_platform.ordering.presentation.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github._hey.order_processing_platform.ordering.application.command.CreateOrderCommand;
import io.github._hey.order_processing_platform.ordering.application.result.CreateOrderResult;
import io.github._hey.order_processing_platform.ordering.application.service.CreateOrderService;

@WebMvcTest(CreateOrderController.class)
class CreateOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CreateOrderService createOrderService;

    @Test
    void createsOrderAndPassesMappedCommandToService() throws Exception {
        given(createOrderService.create(any(CreateOrderCommand.class)))
                .willReturn(new CreateOrderResult("order-001", "AWAITING_INVENTORY_RESERVATION"));

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"customer-001","paymentMethodId":"payment-method-001","orderLines":[{"productId":"product-001","quantity":2}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value("order-001"))
                .andExpect(jsonPath("$.status").value("AWAITING_INVENTORY_RESERVATION"));

        ArgumentCaptor<CreateOrderCommand> commandCaptor = ArgumentCaptor.forClass(CreateOrderCommand.class);
        verify(createOrderService).create(commandCaptor.capture());
        CreateOrderCommand command = commandCaptor.getValue();
        assertThat(command.customerId()).isEqualTo("customer-001");
        assertThat(command.paymentMethodId()).isEqualTo("payment-method-001");
        assertThat(command.orderLines()).singleElement().satisfies(line -> {
            assertThat(line.productId()).isEqualTo("product-001");
            assertThat(line.quantity()).isEqualTo(2);
        });
    }

    @Test
    void returnsAllValidationErrorsAsProblemDetails() throws Exception {
        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":" ","paymentMethodId":" ","orderLines":[{"productId":" ","quantity":0}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request fields are invalid."))
                .andExpect(jsonPath("$.instance").doesNotExist())
                .andExpect(jsonPath("$.errors.length()").value(4))
                .andExpect(jsonPath("$.errors", hasItem(allOf(
                        hasEntry("detail", "customerId is required"),
                        hasEntry("pointer", "#/customerId")
                ))))
                .andExpect(jsonPath("$.errors", hasItem(allOf(
                        hasEntry("detail", "paymentMethodId is required"),
                        hasEntry("pointer", "#/paymentMethodId")
                ))))
                .andExpect(jsonPath("$.errors", hasItem(allOf(
                        hasEntry("detail", "productId is required"),
                        hasEntry("pointer", "#/orderLines/0/productId")
                ))))
                .andExpect(jsonPath("$.errors", hasItem(allOf(
                        hasEntry("detail", "quantity must be greater than or equal to 1"),
                        hasEntry("pointer", "#/orderLines/0/quantity")
                ))));
        verifyNoInteractions(createOrderService);
    }

    @Test
    void returnsValidationProblemWhenOrderLinesAreEmpty() throws Exception {
        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"customer-001","paymentMethodId":"payment-method-001","orderLines":[]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors", hasItem(allOf(
                        hasEntry("detail", "orderLines must not be empty"),
                        hasEntry("pointer", "#/orderLines")
                ))));
        verifyNoInteractions(createOrderService);
    }

    @Test
    void returnsValidationProblemWhenAnOrderLineIsNull() throws Exception {
        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"customer-001","paymentMethodId":"payment-method-001","orderLines":[null]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors", hasItem(allOf(
                        hasEntry("detail", "orderLine is required"),
                        hasEntry("pointer", "#/orderLines/0")
                ))));
        verifyNoInteractions(createOrderService);
    }

    @Test
    void returnsBadRequestWhenRequestBodyIsMalformed() throws Exception {
        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/invalid-request-body"))
                .andExpect(jsonPath("$.title").value("Invalid request body"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("The request body could not be parsed."))
                .andExpect(jsonPath("$.instance").doesNotExist())
                .andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(createOrderService);
    }

    @Test
    void returnsUnsupportedMediaTypeProblemWhenContentTypeIsNotJson() throws Exception {
        mockMvc.perform(post("/orders")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("not-json"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/unsupported-media-type"))
                .andExpect(jsonPath("$.title").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.detail").value("The request content type is not supported."))
                .andExpect(jsonPath("$.instance").doesNotExist())
                .andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(createOrderService);
    }

    @Test
    void returnsNotAcceptableWithoutCreatingOrderWhenAcceptIsUnsupported() throws Exception {
        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_XML)
                        .content("""
                                {
                                  "customerId":"customer-001",
                                  "paymentMethodId":"payment-method-001",
                                  "orderLines":[
                                    {"productId":"product-001","quantity":1}
                                  ]
                                }
                                """))
                .andExpect(status().isNotAcceptable());

        verifyNoInteractions(createOrderService);
    }

    @Test
    void doesNotConvertSpringMvcStandardExceptionToInternalServerError() throws Exception {
        mockMvc.perform(get("/orders"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void returnsInternalServerErrorForUnexpectedException() throws Exception {
        given(createOrderService.create(any(CreateOrderCommand.class))).willThrow(new IllegalStateException("internal detail"));

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"customer-001","paymentMethodId":"payment-method-001","orderLines":[{"productId":"product-001","quantity":1}]}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/internal-server-error"))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                .andExpect(jsonPath("$.instance").doesNotExist());
    }
}
