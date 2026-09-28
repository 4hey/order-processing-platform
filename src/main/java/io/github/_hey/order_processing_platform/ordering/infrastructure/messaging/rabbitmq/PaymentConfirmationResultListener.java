package io.github._hey.order_processing_platform.ordering.infrastructure.messaging.rabbitmq;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import io.github._hey.order_processing_platform.ordering.application.command.PaymentConfirmationResultCommand;
import io.github._hey.order_processing_platform.ordering.application.handler.PaymentConfirmationResultHandler;

@Component
public class PaymentConfirmationResultListener {

	private static final Logger LOGGER = LoggerFactory.getLogger(PaymentConfirmationResultListener.class);

	private final PaymentConfirmationResultPayloadConverter payloadConverter;
	private final PaymentConfirmationResultHandler handler;

	public PaymentConfirmationResultListener(
			PaymentConfirmationResultPayloadConverter payloadConverter,
			PaymentConfirmationResultHandler handler
	) {
		this.payloadConverter = Objects.requireNonNull(payloadConverter, "payloadConverter is required");
		this.handler = Objects.requireNonNull(handler, "handler is required");
	}

	@RabbitListener(
			queues = "${ordering.rabbitmq.payment-confirmation-result.queue:ordering.payment-confirmation-results.queue}",
			autoStartup = "${ordering.rabbitmq.payment-confirmation-result.listener.enabled:true}"
	)
	public void onMessage(Message message) {
		PaymentConfirmationResultCommand command;
		try {
			command = payloadConverter.convert(message);
		} catch (PaymentConfirmationResultPayloadConversionException exception) {
			LOGGER.warn("Discarding unrecordable payment confirmation result message: {}", exception.getMessage());
			return;
		}
		handler.handle(command);
	}
}
