package io.github._hey.order_processing_platform.ordering.presentation.rest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import io.github._hey.order_processing_platform.ordering.application.command.CreateOrderCommand;
import io.github._hey.order_processing_platform.ordering.application.result.CreateOrderResult;
import io.github._hey.order_processing_platform.ordering.application.service.CreateOrderService;

@RestController
@RequestMapping("/orders")
public class CreateOrderController {

    private final CreateOrderService createOrderService;

    public CreateOrderController(CreateOrderService createOrderService) {
        this.createOrderService = createOrderService;
    }

    @PostMapping(
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<CreateOrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        CreateOrderResult result = createOrderService.create(toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(result));
    }

    private static CreateOrderCommand toCommand(CreateOrderRequest request) {
        return new CreateOrderCommand(
                request.customerId(),
                request.paymentMethodId(),
                request.orderLines().stream()
                        .map(line -> new CreateOrderCommand.OrderLineCommand(line.productId(), line.quantity()))
                        .toList()
        );
    }

    private static CreateOrderResponse toResponse(CreateOrderResult result) {
        return new CreateOrderResponse(result.orderId(), result.status());
    }
}
