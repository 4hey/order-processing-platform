package io.github._hey.order_processing_platform.ordering.application.port;

import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public interface OrderIdGenerator {

	OrderId generate();
}
