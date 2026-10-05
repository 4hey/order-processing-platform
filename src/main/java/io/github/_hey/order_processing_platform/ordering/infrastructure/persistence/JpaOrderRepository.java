package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;

@Repository
public class JpaOrderRepository implements OrderRepository {

	private final SpringDataOrderJpaRepository repository;

	public JpaOrderRepository(SpringDataOrderJpaRepository repository) {
		this.repository = repository;
	}

	@Override
	public Optional<Order> findById(OrderId orderId) {
		return repository.findById(orderId.value())
				.map(OrderEntity::toDomain);
	}

	@Override
	public List<Order> findStuckOrderCandidates(
			Collection<OrderStatus> statuses,
			Instant cutoff,
			int limit
	) {
		return repository.findStuckOrderCandidates(
						statuses.stream()
								.map(OrderStatus::name)
								.toList(),
						cutoff,
						PageRequest.of(0, limit)
				)
				.stream()
				.map(OrderEntity::toDomain)
				.toList();
	}

	@Override
	public void save(Order order) {
		repository.findById(order.orderId().value())
				.ifPresentOrElse(
						entity -> entity.updateFrom(order),
						() -> repository.save(OrderEntity.from(order))
				);
	}
}
