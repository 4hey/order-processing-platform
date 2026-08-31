package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
class OrderLineEntityId implements Serializable {

	@Column(name = "order_id", length = 100)
	private String orderId;

	@Column(name = "line_no")
	private Integer lineNo;

	protected OrderLineEntityId() {
	}

	private OrderLineEntityId(String orderId, Integer lineNo) {
		this.orderId = orderId;
		this.lineNo = lineNo;
	}

	static OrderLineEntityId of(String orderId, Integer lineNo) {
		return new OrderLineEntityId(orderId, lineNo);
	}

	String orderId() {
		return orderId;
	}

	Integer lineNo() {
		return lineNo;
	}

	@Override
	public boolean equals(Object object) {
		if (this == object) {
			return true;
		}
		if (!(object instanceof OrderLineEntityId that)) {
			return false;
		}
		return Objects.equals(orderId, that.orderId)
				&& Objects.equals(lineNo, that.lineNo);
	}

	@Override
	public int hashCode() {
		return Objects.hash(orderId, lineNo);
	}
}
