package io.github._hey.order_processing_platform.ordering.application.port;

import io.github._hey.order_processing_platform.ordering.application.outbox.payload.OutboxPayload;

public interface OutboxPayloadSerializer {

	String serialize(OutboxPayload payload);
}
