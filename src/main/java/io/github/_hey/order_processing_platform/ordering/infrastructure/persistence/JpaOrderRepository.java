package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import java.util.Optional;

import org.springframework.stereotype.Repository;

import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderId;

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
	public void save(Order order) {
		repository.findById(order.orderId().value())
				.ifPresentOrElse(
						entity -> entity.updateFrom(order),
						() -> repository.save(OrderEntity.from(order))
				);
	}
}
