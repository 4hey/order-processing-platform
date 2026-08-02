package io.github._hey.order_processing_platform.ordering.infrastructure.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

class UuidOrderIdGeneratorTest {

	@Test
	void generatesOrderId() {
		UuidOrderIdGenerator generator = new UuidOrderIdGenerator();

		OrderId orderId = generator.generate();

		assertThat(orderId.value()).isNotBlank();
		assertThat(UUID.fromString(orderId.value()).toString()).isEqualTo(orderId.value());
	}
}
