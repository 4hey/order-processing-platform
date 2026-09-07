package io.github._hey.order_processing_platform.ordering.infrastructure.scheduling;

import java.util.Objects;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxPublisher;

@Component
@ConditionalOnProperty(
		name = "ordering.outbox-publisher.scheduling.enabled",
		havingValue = "true",
		matchIfMissing = true
)
class OutboxPublisherScheduler {

	private final OutboxPublisher outboxPublisher;

	OutboxPublisherScheduler(OutboxPublisher outboxPublisher) {
		this.outboxPublisher = Objects.requireNonNull(outboxPublisher, "outboxPublisher is required");
	}

	@Scheduled(fixedDelayString = "${ordering.outbox-publisher.fixed-delay-ms:1000}")
	void publishPendingMessages() {
		outboxPublisher.publishPendingMessages();
	}
}
