package io.github._hey.order_processing_platform.ordering.infrastructure.scheduling;

import java.util.Objects;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderDetector;

@Component
@ConditionalOnProperty(
		name = "ordering.stuck-order-detector.scheduling.enabled",
		havingValue = "true",
		matchIfMissing = true
)
class StuckOrderDetectorScheduler {

	private final StuckOrderDetector stuckOrderDetector;

	StuckOrderDetectorScheduler(StuckOrderDetector stuckOrderDetector) {
		this.stuckOrderDetector = Objects.requireNonNull(stuckOrderDetector, "stuckOrderDetector is required");
	}

	@Scheduled(fixedDelayString = "${ordering.stuck-order-detector.fixed-delay-ms:60000}")
	void detectStuckOrders() {
		stuckOrderDetector.detect();
	}
}
