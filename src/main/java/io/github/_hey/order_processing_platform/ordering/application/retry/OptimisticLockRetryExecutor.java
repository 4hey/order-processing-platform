package io.github._hey.order_processing_platform.ordering.application.retry;

import org.springframework.dao.OptimisticLockingFailureException;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public class OptimisticLockRetryExecutor {

	private final int maxAttempts;

	public OptimisticLockRetryExecutor(int maxAttempts) {
		validateMaxAttempts(maxAttempts);
		this.maxAttempts = maxAttempts;
	}

	public void execute(Runnable operation) {
		validateOperation(operation);

		OptimisticLockingFailureException lastFailure = null;
		for (int attempt = 1; attempt <= maxAttempts; attempt++) {
			try {
				operation.run();
				return;
			} catch (OptimisticLockingFailureException exception) {
				lastFailure = exception;
			}
		}

		throw new OptimisticLockRetryExceededException(
				"optimistic lock retry exceeded after " + maxAttempts + " attempts",
				lastFailure
		);
	}

	private static void validateMaxAttempts(int maxAttempts) {
		if (maxAttempts < 1) {
			throw new ApplicationException("maxAttempts must be greater than or equal to 1");
		}
	}

	private static void validateOperation(Runnable operation) {
		if (operation == null) {
			throw new ApplicationException("operation is required");
		}
	}
}
