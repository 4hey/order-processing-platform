package io.github._hey.order_processing_platform.ordering.infrastructure.id;

import java.util.UUID;

import io.github._hey.order_processing_platform.ordering.application.port.OrderIdGenerator;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

public class UuidOrderIdGenerator implements OrderIdGenerator {

	@Override
	public OrderId generate() {
		return OrderId.of(UUID.randomUUID().toString());
	}
}
