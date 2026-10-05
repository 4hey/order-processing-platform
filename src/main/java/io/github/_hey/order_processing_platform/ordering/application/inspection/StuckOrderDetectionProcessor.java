package io.github._hey.order_processing_platform.ordering.application.inspection;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OrderRepository;
import io.github._hey.order_processing_platform.ordering.domain.model.Order;
import io.github._hey.order_processing_platform.ordering.domain.model.OrderStatus;

public class StuckOrderDetectionProcessor {

	private static final Set<OrderStatus> STUCK_DETECTION_TARGET_STATUSES = Set.of(
			OrderStatus.AWAITING_INVENTORY_RESERVATION,
			OrderStatus.AWAITING_PAYMENT_CONFIRMATION
	);

	private final OrderRepository orderRepository;
	private final OrderInspectionRepository orderInspectionRepository;
	private final OrderInspectionIdGenerator orderInspectionIdGenerator;
	private final int detectionBatchSize;

	public StuckOrderDetectionProcessor(
			OrderRepository orderRepository,
			OrderInspectionRepository orderInspectionRepository,
			OrderInspectionIdGenerator orderInspectionIdGenerator,
			int detectionBatchSize
	) {
		validateOrderRepository(orderRepository);
		validateOrderInspectionRepository(orderInspectionRepository);
		validateOrderInspectionIdGenerator(orderInspectionIdGenerator);
		validateBatchSize(detectionBatchSize, "detectionBatchSize");

		this.orderRepository = orderRepository;
		this.orderInspectionRepository = orderInspectionRepository;
		this.orderInspectionIdGenerator = orderInspectionIdGenerator;
		this.detectionBatchSize = detectionBatchSize;
	}

	@Transactional
	public void recordNewStuckOrders(Instant cutoff, Instant detectedAt) {
		List<Order> candidates = orderRepository.findStuckOrderCandidates(
				STUCK_DETECTION_TARGET_STATUSES,
				cutoff,
				detectionBatchSize
		);
		for (Order order : candidates) {
			OrderInspectionView inspectionView = OrderInspectionView.stuckOrder(
					orderInspectionIdGenerator.generate(),
					order,
					detectedAt
			);
			orderInspectionRepository.save(inspectionView);
		}
	}

	private static void validateOrderRepository(OrderRepository orderRepository) {
		if (orderRepository == null) {
			throw new ApplicationException("orderRepository is required");
		}
	}

	private static void validateOrderInspectionRepository(OrderInspectionRepository orderInspectionRepository) {
		if (orderInspectionRepository == null) {
			throw new ApplicationException("orderInspectionRepository is required");
		}
	}

	private static void validateOrderInspectionIdGenerator(OrderInspectionIdGenerator orderInspectionIdGenerator) {
		if (orderInspectionIdGenerator == null) {
			throw new ApplicationException("orderInspectionIdGenerator is required");
		}
	}

	private static void validateBatchSize(int batchSize, String name) {
		if (batchSize < 1) {
			throw new ApplicationException(name + " must be greater than or equal to 1");
		}
	}
}
