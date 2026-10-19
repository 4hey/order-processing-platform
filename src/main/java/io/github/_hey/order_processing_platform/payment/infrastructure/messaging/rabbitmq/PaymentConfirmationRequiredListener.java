package io.github._hey.order_processing_platform.payment.infrastructure.messaging.rabbitmq;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationRequest;
import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationResult;
import io.github._hey.order_processing_platform.payment.application.PaymentConfirmationSimulator;

@Component
public class PaymentConfirmationRequiredListener {

	private static final Logger LOGGER = LoggerFactory.getLogger(PaymentConfirmationRequiredListener.class);

	private final PaymentConfirmationRequiredPayloadConverter payloadConverter;
	private final PaymentConfirmationSimulator simulator;
	private final RabbitMqPaymentConfirmationResultPublisher resultPublisher;

	public PaymentConfirmationRequiredListener(
			PaymentConfirmationRequiredPayloadConverter payloadConverter,
			PaymentConfirmationSimulator simulator,
			RabbitMqPaymentConfirmationResultPublisher resultPublisher
	) {
		this.payloadConverter = Objects.requireNonNull(payloadConverter, "payloadConverter is required");
		this.simulator = Objects.requireNonNull(simulator, "simulator is required");
		this.resultPublisher = Objects.requireNonNull(resultPublisher, "resultPublisher is required");
	}

	@RabbitListener(
			queues = "${payment.simulator.rabbitmq.payment-confirmation-required.queue:payment.payment-confirmation-required.queue}",
			autoStartup = "${payment.simulator.rabbitmq.payment-confirmation-required.listener.enabled:true}"
	)
	public void onMessage(Message message) {
		PaymentConfirmationRequest request;
		try {
			request = payloadConverter.convert(message);
		} catch (PaymentConfirmationRequiredPayloadConversionException exception) {
			LOGGER.warn("Discarding invalid payment confirmation required message: {}", exception.getMessage());
			return;
		}
		PaymentConfirmationResult result = simulator.confirm(request);
		resultPublisher.publish(result);
	}
}
