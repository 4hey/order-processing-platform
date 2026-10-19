package io.github._hey.order_processing_platform.payment.infrastructure.config;

import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("payment.simulator")
public record PaymentSimulatorProperties(Set<String> failedCustomerIds) {

	public PaymentSimulatorProperties {
		failedCustomerIds = failedCustomerIds == null ? Set.of() : Set.copyOf(failedCustomerIds);
	}
}
