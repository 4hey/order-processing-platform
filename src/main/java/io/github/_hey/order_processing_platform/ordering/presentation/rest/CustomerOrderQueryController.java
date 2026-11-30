package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.util.UUID;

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
import jakarta.validation.constraints.NotBlank;

import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderListResult;
import io.github._hey.order_processing_platform.ordering.application.query.CustomerOrderView;
import io.github._hey.order_processing_platform.ordering.application.service.CustomerOrderQueryService;

@RestController
@Validated
@RequestMapping("/customers/{customerId}/orders")
public class CustomerOrderQueryController {

    private final CustomerOrderQueryService customerOrderQueryService;

    public CustomerOrderQueryController(CustomerOrderQueryService customerOrderQueryService) {
        this.customerOrderQueryService = customerOrderQueryService;
    }

    @GetMapping(value = "/{orderId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CustomerOrderResponse> getOrder(
            @PathVariable @NotBlank(message = "customerId is required") String customerId,
            @PathVariable String orderId
    ) {
        String normalizedOrderId = normalizeOrderId(orderId);
        return ResponseEntity.ok(toResponse(customerOrderQueryService.getOrder(customerId, normalizedOrderId)));
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CustomerOrderListResponse> listOrders(
            @PathVariable @NotBlank(message = "customerId is required") String customerId,
            @RequestParam(required = false) @Min(value = 1, message = "limit must be between 1 and 100")
            @Max(value = 100, message = "limit must be between 1 and 100") Integer limit,
            @RequestParam(required = false) String cursor
    ) {
        CustomerOrderListResult result = customerOrderQueryService.listOrders(customerId, limit, cursor);
        return ResponseEntity.ok(toResponse(result));
    }

    private static CustomerOrderResponse toResponse(CustomerOrderView view) {
        return new CustomerOrderResponse(
                view.orderId(),
                view.paymentMethodId(),
                view.orderLines().stream()
                        .map(line -> new CustomerOrderResponse.OrderLineResponse(line.productId(), line.quantity()))
                        .toList(),
                view.status(),
                view.statusChangedAt(),
                "CANCELLED".equals(view.status()) ? view.cancellationReason() : null
        );
    }

    private static CustomerOrderListResponse toResponse(CustomerOrderListResult result) {
        return new CustomerOrderListResponse(
                result.items().stream().map(item -> new CustomerOrderListResponse.CustomerOrderSummaryResponse(
                        item.orderId(), item.status(), item.createdAt(), item.statusChangedAt()
                )).toList(),
                result.nextCursor()
        );
    }

    private static String normalizeOrderId(String orderId) {
        try {
            UUID uuid = UUID.fromString(orderId);
            if (!uuid.toString().equalsIgnoreCase(orderId)) {
                throw new IllegalArgumentException();
            }
            return uuid.toString();
        } catch (IllegalArgumentException exception) {
            throw new InvalidRequestParameterException("orderId must be a valid UUID");
        }
    }
}
