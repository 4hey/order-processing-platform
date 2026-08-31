package io.github._hey.order_processing_platform.ordering.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataOrderJpaRepository extends JpaRepository<OrderEntity, String> {
}
