package io.github._hey.order_processing_platform.ordering.infrastructure.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class UuidOutboxMessageIdGeneratorTest {

	@Test
	void generatesOutboxMessageId() {
		UuidOutboxMessageIdGenerator generator = new UuidOutboxMessageIdGenerator();

		String id = generator.generate();

		assertThat(id).isNotBlank();
		assertThat(UUID.fromString(id).toString()).isEqualTo(id);
	}
}
