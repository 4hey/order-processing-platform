package io.github._hey.order_processing_platform.ordering.application.retry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

import io.github._hey.order_processing_platform.ordering.application.exception.ApplicationException;

class OptimisticLockRetryExecutorTest {

	@Test
	void retriesOptimisticLockFailureUntilOperationSucceeds() {
		OptimisticLockRetryExecutor executor = new OptimisticLockRetryExecutor(3);
		AtomicInteger attempts = new AtomicInteger();

		executor.execute(() -> {
			if (attempts.incrementAndGet() < 3) {
				throw new OptimisticLockingFailureException("conflict");
			}
		});

		assertThat(attempts).hasValue(3);
	}

	@Test
	void throwsExceededExceptionWhenOptimisticLockFailureContinues() {
		OptimisticLockRetryExecutor executor = new OptimisticLockRetryExecutor(2);
		AtomicInteger attempts = new AtomicInteger();

		assertThatThrownBy(() -> executor.execute(() -> {
			attempts.incrementAndGet();
			throw new OptimisticLockingFailureException("conflict");
		}))
				.isInstanceOf(OptimisticLockRetryExceededException.class)
				.hasMessage("optimistic lock retry exceeded after 2 attempts");
		assertThat(attempts).hasValue(2);
	}

	@Test
	void doesNotRetryNonOptimisticLockFailure() {
		OptimisticLockRetryExecutor executor = new OptimisticLockRetryExecutor(3);
		AtomicInteger attempts = new AtomicInteger();

		assertThatThrownBy(() -> executor.execute(() -> {
			attempts.incrementAndGet();
			throw new IllegalStateException("failed");
		}))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("failed");
		assertThat(attempts).hasValue(1);
	}

	@Test
	void rejectsInvalidMaxAttempts() {
		assertThatThrownBy(() -> new OptimisticLockRetryExecutor(0))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("maxAttempts must be greater than or equal to 1");
	}

	@Test
	void rejectsNullOperation() {
		OptimisticLockRetryExecutor executor = new OptimisticLockRetryExecutor(1);

		assertThatThrownBy(() -> executor.execute(null))
				.isInstanceOf(ApplicationException.class)
				.hasMessage("operation is required");
	}
}
