package io.github._hey.order_processing_platform.ordering.infrastructure.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class OrderingInfrastructureConfiguration {

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}
