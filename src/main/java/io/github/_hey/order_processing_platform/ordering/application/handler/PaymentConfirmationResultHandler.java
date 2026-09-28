package io.github._hey.order_processing_platform.ordering.application.handler;

import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;
import io.github._hey.order_processing_platform.ordering.application.retry.OptimisticLockRetryExecutor;
import io.github._hey.order_processing_platform.ordering.application.service.HandlePaymentConfirmationResultService;

@Component
public class PaymentConfirmationResultHandler {

	private final OptimisticLockRetryExecutor optimisticLockRetryExecutor;
	private final HandlePaymentConfirmationResultService service;

	public PaymentConfirmationResultHandler(
			OptimisticLockRetryExecutor optimisticLockRetryExecutor,
			HandlePaymentConfirmationResultService service
	) {
		validateOptimisticLockRetryExecutor(optimisticLockRetryExecutor);
		validateService(service);
		this.optimisticLockRetryExecutor = optimisticLockRetryExecutor;
		this.service = service;
	}

	public void handle(PaymentConfirmationResultCommand command) {
		validateCommand(command);
		optimisticLockRetryExecutor.execute(() -> service.handle(command));
	}

	private static void validateOptimisticLockRetryExecutor(OptimisticLockRetryExecutor optimisticLockRetryExecutor) {
		if (optimisticLockRetryExecutor == null) {
			throw new ApplicationException("optimisticLockRetryExecutor is required");
		}
	}

	private static void validateService(HandlePaymentConfirmationResultService service) {
		if (service == null) {
			throw new ApplicationException("handlePaymentConfirmationResultService is required");
		}
	}

	private static void validateCommand(PaymentConfirmationResultCommand command) {
		if (command == null) {
			throw new ApplicationException("command is required");
		}
	}
}
