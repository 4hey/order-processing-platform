package io.github._hey.order_processing_platform;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class OrderProcessingPlatformApplicationTests {

	@Test
	void contextLoads() {
	}

}
