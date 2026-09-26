package io.github._hey.order_processing_platform.ordering.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github._hey.order_processing_platform.ordering.application.retry.OptimisticLockRetryExecutor;

@Configuration
public class OrderingApplicationConfiguration {

	@Bean
	public OptimisticLockRetryExecutor optimisticLockRetryExecutor(
			@Value("${ordering.optimistic-lock-retry.max-attempts:3}") int maxAttempts
	) {
		return new OptimisticLockRetryExecutor(maxAttempts);
	}
}
