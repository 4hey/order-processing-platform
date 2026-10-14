package io.github._hey.order_processing_platform.ordering.infrastructure.config;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessageProcessingStartProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessagePublishProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.StaleOutboxMessageRecoveryProcessor;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderDetectionProcessor;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderDetector;
import io.github._hey.order_processing_platform.ordering.application.inspection.StuckOrderResolutionProcessor;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessagePublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxProcessingTokenGenerator;
import io.github._hey.order_processing_platform.ordering.application.retry.OptimisticLockRetryExecutor;

@Configuration
public class OrderingApplicationConfiguration {

	@Bean
	public OptimisticLockRetryExecutor optimisticLockRetryExecutor(
			@Value("${ordering.optimistic-lock-retry.max-attempts:3}") int maxAttempts
	) {
		return new OptimisticLockRetryExecutor(maxAttempts);
	}

	@Bean
	public OutboxMessagePublishProcessor outboxMessagePublishProcessor(
			OutboxMessageRepository outboxMessageRepository,
			OrderInspectionRepository orderInspectionRepository,
			OrderInspectionIdGenerator orderInspectionIdGenerator,
			OutboxMessagePublisher outboxMessagePublisher,
			Clock clock,
			@Value("${ordering.outbox-publisher.max-publish-failure-count:3}") int maxPublishFailureCount
	) {
		return new OutboxMessagePublishProcessor(
				outboxMessageRepository,
				orderInspectionRepository,
				orderInspectionIdGenerator,
				outboxMessagePublisher,
				clock,
				maxPublishFailureCount
		);
	}

	@Bean
	public OutboxMessageProcessingStartProcessor outboxMessageProcessingStartProcessor(
			OutboxMessageRepository outboxMessageRepository,
			OutboxProcessingTokenGenerator processingTokenGenerator,
			Clock clock,
			@Value("${ordering.outbox-publisher.processing-start-batch-size:100}") int batchSize
	) {
		return new OutboxMessageProcessingStartProcessor(
				outboxMessageRepository,
				processingTokenGenerator,
				clock,
				batchSize
		);
	}

	@Bean
	public StaleOutboxMessageRecoveryProcessor staleOutboxMessageRecoveryProcessor(
			OutboxMessageRepository outboxMessageRepository,
			Clock clock,
			@Value("${ordering.outbox-publisher.processing-timeout:PT5M}") Duration processingTimeout,
			@Value("${ordering.outbox-publisher.recovery-batch-size:100}") int batchSize
	) {
		return new StaleOutboxMessageRecoveryProcessor(
				outboxMessageRepository,
				clock,
				processingTimeout,
				batchSize
		);
	}

	@Bean
	public StuckOrderResolutionProcessor stuckOrderResolutionProcessor(
			OrderInspectionRepository orderInspectionRepository,
			@Value("${ordering.stuck-order-detector.resolution-batch-size:100}") int resolutionBatchSize
	) {
		return new StuckOrderResolutionProcessor(orderInspectionRepository, resolutionBatchSize);
	}

	@Bean
	public StuckOrderDetectionProcessor stuckOrderDetectionProcessor(
			OrderRepository orderRepository,
			OrderInspectionRepository orderInspectionRepository,
			OrderInspectionIdGenerator orderInspectionIdGenerator,
			@Value("${ordering.stuck-order-detector.detection-batch-size:100}") int detectionBatchSize
	) {
		return new StuckOrderDetectionProcessor(
				orderRepository,
				orderInspectionRepository,
				orderInspectionIdGenerator,
				detectionBatchSize
		);
	}

	@Bean
	public StuckOrderDetector stuckOrderDetector(
			Clock clock,
			@Value("${ordering.stuck-order-detector.threshold:PT30M}") Duration threshold,
			StuckOrderResolutionProcessor resolutionProcessor,
			StuckOrderDetectionProcessor detectionProcessor
	) {
		return new StuckOrderDetector(
				clock,
				threshold,
				resolutionProcessor,
				detectionProcessor
		);
	}
}
