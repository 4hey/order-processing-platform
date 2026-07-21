package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;

public interface DomainEvent {

	Instant occurredAt();
}
