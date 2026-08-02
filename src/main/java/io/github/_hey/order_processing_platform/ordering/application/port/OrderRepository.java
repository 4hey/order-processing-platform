package io.github._hey.order_processing_platform.ordering.application.port;

import io.github._hey.order_processing_platform.ordering.domain.model.Order;

public interface OrderRepository {

	void save(Order order);
}
