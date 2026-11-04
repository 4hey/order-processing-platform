package io.github._hey.order_processing_platform.ordering.application.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class CreateOrderCommandTest {

	@Test
	void createsCreateOrderCommand() {
		CreateOrderCommand.OrderLineCommand orderLine = new CreateOrderCommand.OrderLineCommand("product-001", 2);

		CreateOrderCommand command = new CreateOrderCommand("customer-001", "payment-method-001", List.of(orderLine));

		assertThat(command.customerId()).isEqualTo("customer-001");
		assertThat(command.paymentMethodId()).isEqualTo("payment-method-001");
		assertThat(command.orderLines()).containsExactly(orderLine);
	}

	@Test
	void orderLinesCannotBeChangedThroughOriginalList() {
		CreateOrderCommand.OrderLineCommand orderLine = new CreateOrderCommand.OrderLineCommand("product-001", 2);
		List<CreateOrderCommand.OrderLineCommand> orderLines = new ArrayList<>();
		orderLines.add(orderLine);
		CreateOrderCommand command = new CreateOrderCommand("customer-001", "payment-method-001", orderLines);

		orderLines.add(new CreateOrderCommand.OrderLineCommand("product-002", 1));

		assertThat(command.orderLines()).containsExactly(orderLine);
	}

	@Test
	void exposesImmutableOrderLines() {
		CreateOrderCommand command = new CreateOrderCommand(
				"customer-001",
				"payment-method-001",
				List.of(new CreateOrderCommand.OrderLineCommand("product-001", 2))
		);

		assertThatThrownBy(() -> command.orderLines().add(new CreateOrderCommand.OrderLineCommand("product-002", 1)))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsNullCustomerId() {
		assertThatThrownBy(() -> new CreateOrderCommand(
				null,
				"payment-method-001",
				List.of(new CreateOrderCommand.OrderLineCommand("product-001", 2))
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("customerId is required");
	}

	@Test
	void rejectsNullOrderLines() {
		assertThatThrownBy(() -> new CreateOrderCommand("customer-001", "payment-method-001", null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderLines is required");
	}

	@Test
	void rejectsEmptyOrderLines() {
		assertThatThrownBy(() -> new CreateOrderCommand("customer-001", "payment-method-001", List.of()))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderLines is required");
	}

	@Test
	void rejectsOrderLinesContainingNull() {
		List<CreateOrderCommand.OrderLineCommand> orderLines = new ArrayList<>();
		orderLines.add(new CreateOrderCommand.OrderLineCommand("product-001", 2));
		orderLines.add(null);

		assertThatThrownBy(() -> new CreateOrderCommand("customer-001", "payment-method-001", orderLines))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("orderLine is required");
	}

	@Test
	void rejectsNullProductId() {
		assertThatThrownBy(() -> new CreateOrderCommand.OrderLineCommand(null, 2))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("productId is required");
	}

	@Test
	void rejectsNullPaymentMethodId() {
		assertThatThrownBy(() -> new CreateOrderCommand(
				"customer-001", null, List.of(new CreateOrderCommand.OrderLineCommand("product-001", 2))
		))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("paymentMethodId is required");
	}

}
