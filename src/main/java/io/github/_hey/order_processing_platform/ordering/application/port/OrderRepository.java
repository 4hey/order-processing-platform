package io.github._hey.order_processing_platform.ordering.application.port;

import java.util.Optional;

import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public interface OrderRepository {

	Optional<Order> findById(OrderId orderId);

	void save(Order order);
}
