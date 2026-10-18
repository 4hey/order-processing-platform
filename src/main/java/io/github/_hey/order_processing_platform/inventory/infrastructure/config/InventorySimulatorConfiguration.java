package io.github._hey.order_processing_platform.inventory.infrastructure.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github._hey.order_processing_platform.inventory.application.InventoryReservationSimulator;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(InventorySimulatorProperties.class)
public class InventorySimulatorConfiguration {

	@Bean
	InventoryReservationSimulator inventoryReservationSimulator(
			InventorySimulatorProperties properties,
			Clock clock
	) {
		return new InventoryReservationSimulator(properties.unavailableProductIds(), clock);
	}
}
