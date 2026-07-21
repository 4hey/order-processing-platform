package io.github._hey.order_processing_platform.ordering.domain.event;

import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.domain.model.DomainException;

final class EventTimeValidator {

	private EventTimeValidator() {
	}

	static void validate(Instant occurredAt, String name) {
		if (occurredAt == null) {
			throw new DomainException(name + " is required");
		}
	}
}
