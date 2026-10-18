package io.github._hey.order_processing_platform.inventory.infrastructure.config;

import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("inventory.simulator")
public record InventorySimulatorProperties(Set<String> unavailableProductIds) {

	public InventorySimulatorProperties {
		unavailableProductIds = unavailableProductIds == null ? Set.of() : Set.copyOf(unavailableProductIds);
	}
}
