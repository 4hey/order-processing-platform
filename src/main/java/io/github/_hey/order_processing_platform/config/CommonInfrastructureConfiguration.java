package io.github._hey.order_processing_platform.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class CommonInfrastructureConfiguration {

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}
