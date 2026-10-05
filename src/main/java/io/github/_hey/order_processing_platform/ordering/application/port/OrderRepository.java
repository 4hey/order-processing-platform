package io.github._hey.order_processing_platform.ordering.application.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;

public interface OrderRepository {

	Optional<Order> findById(OrderId orderId);

	List<Order> findStuckOrderCandidates(Collection<OrderStatus> statuses, Instant cutoff, int limit);

	void save(Order order);
}
