package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github._hey.order_processing_platform.ordering.domain.model.CancellationReason;
import io.github._hey.order_processing_platform.ordering.domain.model.CustomerId;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderLine;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;
import io.github._hey.order_processing_platform.ordering.domain.model.PaymentMethodId;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "orders")
class OrderEntity {

	@Id
	@Column(name = "order_id", length = 100)
	private String orderId;

	@Column(name = "customer_id", nullable = false, length = 100)
	private String customerId;

	@Column(name = "payment_method_id", nullable = false, length = 100)
	private String paymentMethodId;

	@Column(name = "status", nullable = false, length = 50)
	private String status;

	@Column(name = "cancellation_reason", length = 50)
	private String cancellationReason;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "status_changed_at", nullable = false)
	private Instant statusChangedAt;

	@Column(name = "confirmed_at")
	private Instant confirmedAt;

	@Column(name = "cancelled_at")
	private Instant cancelledAt;

	@Version
	@Column(name = "version", nullable = false)
	private Long version;

	@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<OrderLineEntity> orderLines = new ArrayList<>();

	protected OrderEntity() {
	}

	private OrderEntity(Order order) {
		this.orderId = order.orderId().value();
		this.customerId = order.customerId().value();
		this.paymentMethodId = order.paymentMethodId().value();
		this.status = order.status().name();
		this.cancellationReason = cancellationReasonValue(order.cancellationReason());
		this.createdAt = order.createdAt();
		this.statusChangedAt = order.statusChangedAt();
		this.confirmedAt = order.confirmedAt();
		this.cancelledAt = order.cancelledAt();
		for (int index = 0; index < order.orderLines().size(); index++) {
			this.orderLines.add(OrderLineEntity.from(this, index + 1, order.orderLines().get(index)));
		}
	}

	static OrderEntity from(Order order) {
		return new OrderEntity(order);
	}

	void updateFrom(Order order) {
		this.customerId = order.customerId().value();
		this.paymentMethodId = order.paymentMethodId().value();
		this.status = order.status().name();
		this.cancellationReason = cancellationReasonValue(order.cancellationReason());
		this.createdAt = order.createdAt();
		this.statusChangedAt = order.statusChangedAt();
		this.confirmedAt = order.confirmedAt();
		this.cancelledAt = order.cancelledAt();
	}

	Order toDomain() {
		List<OrderLine> domainOrderLines = orderLines.stream()
				.sorted(Comparator.comparing(OrderLineEntity::lineNo))
				.map(OrderLineEntity::toDomain)
				.toList();
		return Order.reconstruct(
				OrderId.of(orderId),
				CustomerId.of(customerId),
				PaymentMethodId.of(paymentMethodId),
				domainOrderLines,
				OrderStatus.valueOf(status),
				cancellationReasonValue(cancellationReason),
				createdAt,
				statusChangedAt,
				confirmedAt,
				cancelledAt
		);
	}

	String orderId() {
		return orderId;
	}

	private static String cancellationReasonValue(CancellationReason cancellationReason) {
		if (cancellationReason == null) {
			return null;
		}
		return cancellationReason.name();
	}

	private static CancellationReason cancellationReasonValue(String cancellationReason) {
		if (cancellationReason == null) {
			return null;
		}
		return CancellationReason.valueOf(cancellationReason);
	}
}
