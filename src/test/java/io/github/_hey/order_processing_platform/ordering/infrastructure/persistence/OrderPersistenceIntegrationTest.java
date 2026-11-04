package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import io.github._hey.order_processing_platform.ordering.application.command.CreateOrderCommand;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.result.CreateOrderResult;
import io.github._hey.order_processing_platform.ordering.application.service.CreateOrderService;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;
import jakarta.persistence.EntityManager;

@SpringBootTest
@Testcontainers
class OrderPersistenceIntegrationTest {

	private static final Instant ITEMS_RESERVED_AT = Instant.parse("2026-07-19T01:00:00Z");

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgres:16-alpine")
	);

	@Autowired
	private CreateOrderService createOrderService;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@DynamicPropertySource
	static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@BeforeEach
	void deleteRows() {
		jdbcTemplate.update("DELETE FROM order_lines");
		jdbcTemplate.update("DELETE FROM outbox_messages");
		jdbcTemplate.update("DELETE FROM orders");
	}

	@Test
	@Transactional
	void createOrderStoresOrderLinesAndOutboxMessage() {
		CreateOrderResult result = createOrderService.create(createOrderCommand(
				"customer-001",
				List.of(
						new CreateOrderCommand.OrderLineCommand("product-001", 2),
						new CreateOrderCommand.OrderLineCommand("product-002", 1)
				)
		));
		entityManager.flush();
		entityManager.clear();

		assertThat(result.status()).isEqualTo(OrderStatus.AWAITING_INVENTORY_RESERVATION.name());
		assertThat(count("orders")).isEqualTo(1);
		assertThat(count("order_lines")).isEqualTo(2);
		assertThat(count("outbox_messages")).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM orders WHERE order_id = ?",
				String.class,
				result.orderId()
		)).isEqualTo(OrderStatus.AWAITING_INVENTORY_RESERVATION.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM order_lines WHERE order_id = ? AND product_id = ? AND quantity = ?",
				Integer.class,
				result.orderId(),
				"product-001",
				2
		)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM outbox_messages
						WHERE id = ?
						  AND event_type = ?
						  AND aggregate_type = ?
						  AND aggregate_id = ?
						  AND status = ?
						  AND exchange = ?
						  AND routing_key = ?
						  AND jsonb_typeof(payload) = 'object'
						  AND payload ->> 'messageId' = ?
						  AND payload ->> 'orderId' = ?
						  AND jsonb_typeof(payload -> 'orderLines') = 'array'
						  AND jsonb_array_length(payload -> 'orderLines') = ?
						""",
				Integer.class,
				"outbox-message-001",
				"InventoryReservationRequired",
				"Order",
				result.orderId(),
				"PENDING",
				"ordering.events",
				"inventory.reservation.required",
				"outbox-message-001",
				result.orderId(),
				2
		)).isEqualTo(1);

		Order order = orderRepository.findById(OrderId.of(result.orderId())).orElseThrow();
		assertThat(order.orderId()).isEqualTo(OrderId.of(result.orderId()));
		assertThat(order.customerId()).isEqualTo(CustomerId.of("customer-001"));
		assertThat(order.paymentMethodId()).isEqualTo(PaymentMethodId.of("payment-method-001"));
		assertThat(order.status()).isEqualTo(OrderStatus.AWAITING_INVENTORY_RESERVATION);
		assertThat(order.orderLines()).containsExactly(
				OrderLine.of(ProductId.of("product-001"), Quantity.of(2)),
				OrderLine.of(ProductId.of("product-002"), Quantity.of(1))
		);
	}

	@Test
	@Transactional
	void saveExistingOrderUpdatesStatusAndIncrementsVersion() {
		CreateOrderResult result = createOrderService.create(createOrderCommand(
				"customer-001",
				List.of(
						new CreateOrderCommand.OrderLineCommand("product-001", 2),
						new CreateOrderCommand.OrderLineCommand("product-002", 1)
				)
		));
		entityManager.flush();
		entityManager.clear();
		Long versionBeforeUpdate = jdbcTemplate.queryForObject(
				"SELECT version FROM orders WHERE order_id = ?",
				Long.class,
				result.orderId()
		);
		Order order = orderRepository.findById(OrderId.of(result.orderId())).orElseThrow();

		order.markItemsReserved(ITEMS_RESERVED_AT);
		orderRepository.save(order);
		entityManager.flush();
		entityManager.clear();

		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM orders WHERE order_id = ?",
				String.class,
				result.orderId()
		)).isEqualTo(OrderStatus.AWAITING_PAYMENT_CONFIRMATION.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status_changed_at FROM orders WHERE order_id = ?",
				Instant.class,
				result.orderId()
		)).isEqualTo(ITEMS_RESERVED_AT);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT version FROM orders WHERE order_id = ?",
				Long.class,
				result.orderId()
		)).isEqualTo(versionBeforeUpdate + 1);
		assertThat(count("order_lines")).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject(
				"""
						SELECT COUNT(*)
						FROM order_lines
						WHERE order_id = ?
						  AND product_id = ?
						  AND quantity = ?
						""",
				Integer.class,
				result.orderId(),
				"product-001",
				2
		)).isEqualTo(1);
	}

	@Test
	void detectsOptimisticLockConflictWhenSavingStaleOrder() {
		CreateOrderResult result = createOrderService.create(createOrderCommand(
				"customer-001",
				List.of(new CreateOrderCommand.OrderLineCommand("product-001", 2))
		));
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		TransactionTemplate concurrentTransaction = new TransactionTemplate(transactionManager);
		concurrentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
			Order staleOrder = orderRepository.findById(OrderId.of(result.orderId())).orElseThrow();
			concurrentTransaction.executeWithoutResult(concurrentStatus -> {
				Order concurrentOrder = orderRepository.findById(OrderId.of(result.orderId())).orElseThrow();
				concurrentOrder.cancelDueToInventoryShortage(ITEMS_RESERVED_AT);
				orderRepository.save(concurrentOrder);
			});

			staleOrder.markItemsReserved(ITEMS_RESERVED_AT);
			orderRepository.save(staleOrder);
		}))
				.isInstanceOf(OptimisticLockingFailureException.class);

		assertThat(orderStatus(result.orderId())).isEqualTo(OrderStatus.CANCELLED.name());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT version FROM orders WHERE order_id = ?",
				Long.class,
				result.orderId()
		)).isEqualTo(1);
	}

	private int count(String tableName) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + tableName, Integer.class);
	}

	private String orderStatus(String orderId) {
		return jdbcTemplate.queryForObject(
				"SELECT status FROM orders WHERE order_id = ?",
				String.class,
				orderId
		);
	}

	private static CreateOrderCommand createOrderCommand(
			String customerId,
			List<CreateOrderCommand.OrderLineCommand> orderLines
	) {
		return new CreateOrderCommand(customerId, "payment-method-001", orderLines);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedOutboxMessageIdGeneratorConfiguration {

		@Bean
		@Primary
		OutboxMessageIdGenerator fixedOutboxMessageIdGenerator() {
			return () -> "outbox-message-001";
		}
	}
}
