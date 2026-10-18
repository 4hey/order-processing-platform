package io.github._hey.order_processing_platform.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class InventoryReservationRequestTest {

	@Test
	void createsInventoryReservationRequest() {
		InventoryReservationRequest.OrderLine orderLine =
				new InventoryReservationRequest.OrderLine("product-001");

		InventoryReservationRequest request = new InventoryReservationRequest(
				"request-001",
				"order-001",
				List.of(orderLine)
		);

		assertThat(request.messageId()).isEqualTo("request-001");
		assertThat(request.orderId()).isEqualTo("order-001");
		assertThat(request.orderLines()).containsExactly(orderLine);
	}

	@Test
	void orderLinesCannotBeChangedThroughOriginalList() {
		InventoryReservationRequest.OrderLine orderLine =
				new InventoryReservationRequest.OrderLine("product-001");
		List<InventoryReservationRequest.OrderLine> orderLines = new ArrayList<>();
		orderLines.add(orderLine);
		InventoryReservationRequest request = new InventoryReservationRequest(
				"request-001",
				"order-001",
				orderLines
		);

		orderLines.add(new InventoryReservationRequest.OrderLine("product-002"));

		assertThat(request.orderLines()).containsExactly(orderLine);
	}

	@Test
	void exposesImmutableOrderLines() {
		InventoryReservationRequest request = request();

		assertThatThrownBy(() -> request.orderLines().add(
				new InventoryReservationRequest.OrderLine("product-002")
		))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsNullMessageId() {
		assertThatThrownBy(() -> new InventoryReservationRequest(
				null,
				"order-001",
				List.of(new InventoryReservationRequest.OrderLine("product-001"))
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("messageId is required");
	}

	@Test
	void rejectsNullOrderId() {
		assertThatThrownBy(() -> new InventoryReservationRequest(
				"request-001",
				null,
				List.of(new InventoryReservationRequest.OrderLine("product-001"))
		))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("orderId is required");
	}

	@Test
	void rejectsNullOrderLines() {
		assertThatThrownBy(() -> new InventoryReservationRequest("request-001", "order-001", null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("orderLines are required");
	}

	@Test
	void rejectsOrderLinesContainingNull() {
		List<InventoryReservationRequest.OrderLine> orderLines = new ArrayList<>();
		orderLines.add(new InventoryReservationRequest.OrderLine("product-001"));
		orderLines.add(null);

		assertThatThrownBy(() -> new InventoryReservationRequest("request-001", "order-001", orderLines))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void rejectsNullProductId() {
		assertThatThrownBy(() -> new InventoryReservationRequest.OrderLine(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("productId is required");
	}

	private static InventoryReservationRequest request() {
		return new InventoryReservationRequest(
				"request-001",
				"order-001",
				List.of(new InventoryReservationRequest.OrderLine("product-001"))
		);
	}
}
