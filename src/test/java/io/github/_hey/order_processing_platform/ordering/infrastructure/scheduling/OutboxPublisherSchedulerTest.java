package io.github._hey.order_processing_platform.ordering.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import io.github._hey.order_processing_platform.ordering.application.inspection.IssueType;
import io.github._hey.order_processing_platform.ordering.application.inspection.OrderInspectionView;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessage;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxMessagePublishProcessor;
import io.github._hey.order_processing_platform.ordering.application.outbox.OutboxPublisher;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionIdGenerator;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionRepository;
import io.github._hey.order_processing_platform.ordering.application.port.OutboxMessageRepository;

class OutboxPublisherSchedulerTest {

	@Test
	void publishesPendingMessagesThroughOutboxPublisher() {
		CapturingOutboxPublisher publisher = new CapturingOutboxPublisher();
		OutboxPublisherScheduler scheduler = new OutboxPublisherScheduler(publisher);

		scheduler.publishPendingMessages();

		assertThat(publisher.publishPendingMessagesCount).isEqualTo(1);
	}

	@Test
	void schedulesPublishPendingMessagesWithConfiguredFixedDelay() throws Exception {
		Method method = OutboxPublisherScheduler.class.getDeclaredMethod("publishPendingMessages");

		Scheduled scheduled = method.getAnnotation(Scheduled.class);

		assertThat(scheduled.fixedDelayString()).isEqualTo("${ordering.outbox-publisher.fixed-delay-ms:1000}");
	}

	@Test
	void rejectsNullOutboxPublisher() {
		assertThatThrownBy(() -> new OutboxPublisherScheduler(null))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("outboxPublisher is required");
	}

	private static class CapturingOutboxPublisher extends OutboxPublisher {

		private int publishPendingMessagesCount;

		private CapturingOutboxPublisher() {
			super(new NoopOutboxMessageRepository(), new NoopOutboxMessagePublishProcessor(), 1);
		}

		@Override
		public void publishPendingMessages() {
			publishPendingMessagesCount++;
		}
	}

	private static class NoopOutboxMessageRepository implements OutboxMessageRepository {

		@Override
		public void saveAll(List<OutboxMessage> messages) {
		}

		@Override
		public List<OutboxMessage> findPendingMessages(int limit) {
			return List.of();
		}

		@Override
		public void save(OutboxMessage message) {
		}
	}

	private static class NoopOutboxMessagePublishProcessor extends OutboxMessagePublishProcessor {

		private NoopOutboxMessagePublishProcessor() {
			super(
					new NoopOutboxMessageRepository(),
					new NoopOrderInspectionRepository(),
					new NoopOrderInspectionIdGenerator(),
					message -> {
					},
					java.time.Clock.systemUTC(),
					1
			);
		}

		@Override
		public void publishOne(OutboxMessage message) {
		}
	}

	private static class NoopOrderInspectionRepository implements OrderInspectionRepository {

		@Override
		public void save(OrderInspectionView inspectionView) {
		}

		@Override
		public boolean existsUnresolvedIssue(IssueType issueType, String issueKey) {
			return false;
		}

		@Override
		public List<OrderInspectionView> findResolvableStuckOrders(int limit) {
			return List.of();
		}
	}

	private static class NoopOrderInspectionIdGenerator implements OrderInspectionIdGenerator {

		@Override
		public String generate() {
			return "inspection-001";
		}
	}
}
