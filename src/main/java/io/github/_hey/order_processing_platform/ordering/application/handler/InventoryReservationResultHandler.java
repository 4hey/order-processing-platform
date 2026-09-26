package io.github._hey.order_processing_platform.ordering.application.handler;

import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.command.InventoryReservationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.retry.OptimisticLockRetryExecutor;
import io.github._hey.order_processing_platform.ordering.application.service.HandleInventoryReservationResultService;

@Component
public class InventoryReservationResultHandler {

	private final OptimisticLockRetryExecutor optimisticLockRetryExecutor;
	private final HandleInventoryReservationResultService service;

	public InventoryReservationResultHandler(
			OptimisticLockRetryExecutor optimisticLockRetryExecutor,
			HandleInventoryReservationResultService service
	) {
		validateOptimisticLockRetryExecutor(optimisticLockRetryExecutor);
		validateService(service);
		this.optimisticLockRetryExecutor = optimisticLockRetryExecutor;
		this.service = service;
	}

	public void handle(InventoryReservationResultCommand command) {
		validateCommand(command);
		optimisticLockRetryExecutor.execute(() -> service.handle(command));
	}

	private static void validateOptimisticLockRetryExecutor(OptimisticLockRetryExecutor optimisticLockRetryExecutor) {
		if (optimisticLockRetryExecutor == null) {
			throw new ApplicationException("optimisticLockRetryExecutor is required");
		}
	}

	private static void validateService(HandleInventoryReservationResultService service) {
		if (service == null) {
			throw new ApplicationException("handleInventoryReservationResultService is required");
		}
	}

	private static void validateCommand(InventoryReservationResultCommand command) {
		if (command == null) {
			throw new ApplicationException("command is required");
		}
	}
}
