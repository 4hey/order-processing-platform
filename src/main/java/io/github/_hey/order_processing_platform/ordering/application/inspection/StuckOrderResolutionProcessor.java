package io.github._hey.order_processing_platform.ordering.application.inspection;

import java.time.Instant;

import org.springframework.transaction.annotation.Transactional;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;

public class StuckOrderResolutionProcessor {

	private final OrderInspectionRepository orderInspectionRepository;
	private final int resolutionBatchSize;

	public StuckOrderResolutionProcessor(
			OrderInspectionRepository orderInspectionRepository,
			int resolutionBatchSize
	) {
		validateOrderInspectionRepository(orderInspectionRepository);
		validateBatchSize(resolutionBatchSize, "resolutionBatchSize");

		this.orderInspectionRepository = orderInspectionRepository;
		this.resolutionBatchSize = resolutionBatchSize;
	}

	@Transactional
	public void resolveResolvableStuckOrders(Instant resolvedAt) {
		for (OrderInspectionView inspectionView : orderInspectionRepository.findResolvableStuckOrders(resolutionBatchSize)) {
			orderInspectionRepository.save(inspectionView.resolved(resolvedAt));
		}
	}

	private static void validateOrderInspectionRepository(OrderInspectionRepository orderInspectionRepository) {
		if (orderInspectionRepository == null) {
			throw new ApplicationException("orderInspectionRepository is required");
		}
	}

	private static void validateBatchSize(int batchSize, String name) {
		if (batchSize < 1) {
			throw new ApplicationException(name + " must be greater than or equal to 1");
		}
	}
}
