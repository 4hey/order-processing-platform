package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.ProductId;
import io.github._hey.order_processing_platform.ordering.domain.model.Quantity;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_lines")
class OrderLineEntity {

	@EmbeddedId
	private OrderLineEntityId id;

	@ManyToOne(fetch = FetchType.LAZY)
	@MapsId("orderId")
	@JoinColumn(name = "order_id")
	private OrderEntity order;

	@Column(name = "product_id", nullable = false, length = 100)
	private String productId;

	@Column(name = "quantity", nullable = false)
	private int quantity;

	protected OrderLineEntity() {
	}

	private OrderLineEntity(OrderEntity order, int lineNo, OrderLine orderLine) {
		this.id = OrderLineEntityId.of(order.orderId(), lineNo);
		this.order = order;
		this.productId = orderLine.productId().value();
		this.quantity = orderLine.quantity().value();
	}

	static OrderLineEntity from(OrderEntity order, int lineNo, OrderLine orderLine) {
		return new OrderLineEntity(order, lineNo, orderLine);
	}

	OrderLine toDomain() {
		return OrderLine.of(ProductId.of(productId), Quantity.of(quantity));
	}

	Integer lineNo() {
		return id.lineNo();
	}
}
