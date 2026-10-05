package io.github._hey.order_processing_platform.ordering.application.inspection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public class StuckOrderDetector {

	private final Clock clock;
	private final Duration threshold;
	private final StuckOrderResolutionProcessor resolutionProcessor;
	private final StuckOrderDetectionProcessor detectionProcessor;

	public StuckOrderDetector(
			Clock clock,
			Duration threshold,
			StuckOrderResolutionProcessor resolutionProcessor,
			StuckOrderDetectionProcessor detectionProcessor
	) {
		validateClock(clock);
		validateThreshold(threshold);
		validateResolutionProcessor(resolutionProcessor);
		validateDetectionProcessor(detectionProcessor);

		this.clock = clock;
		this.threshold = threshold;
		this.resolutionProcessor = resolutionProcessor;
		this.detectionProcessor = detectionProcessor;
	}

	public void detect() {
		Instant now = Instant.now(clock);
		Instant cutoff = now.minus(threshold);

		resolutionProcessor.resolveResolvableStuckOrders(now);
		detectionProcessor.recordNewStuckOrders(cutoff, now);
	}

	private static void validateClock(Clock clock) {
		if (clock == null) {
			throw new ApplicationException("clock is required");
		}
	}

	private static void validateThreshold(Duration threshold) {
		if (threshold == null || threshold.isZero() || threshold.isNegative()) {
			throw new ApplicationException("threshold must be greater than zero");
		}
	}

	private static void validateResolutionProcessor(StuckOrderResolutionProcessor resolutionProcessor) {
		if (resolutionProcessor == null) {
			throw new ApplicationException("resolutionProcessor is required");
		}
	}

	private static void validateDetectionProcessor(StuckOrderDetectionProcessor detectionProcessor) {
		if (detectionProcessor == null) {
			throw new ApplicationException("detectionProcessor is required");
		}
	}
}
