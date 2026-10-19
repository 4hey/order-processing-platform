package io.github._hey.order_processing_platform.payment.infrastructure.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationSimulator;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PaymentSimulatorProperties.class)
public class PaymentSimulatorConfiguration {

	@Bean
	PaymentConfirmationSimulator paymentConfirmationSimulator(
			PaymentSimulatorProperties properties,
			Clock clock
	) {
		return new PaymentConfirmationSimulator(properties.failedCustomerIds(), clock);
	}
}
