package io.github._hey.order_processing_platform.ordering.application.retry;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

public class OptimisticLockRetryExceededException extends ApplicationException {

	public OptimisticLockRetryExceededException(String message, Throwable cause) {
		super(message, cause);
	}
}
