package io.github._hey.order_processing_platform;

import org.springframework.boot.SpringApplication;

public class TestOrderProcessingPlatformApplication {

	public static void main(String[] args) {
		SpringApplication.from(OrderProcessingPlatformApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
