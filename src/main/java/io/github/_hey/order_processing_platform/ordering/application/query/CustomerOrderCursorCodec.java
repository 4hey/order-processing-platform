package io.github._hey.order_processing_platform.ordering.application.query;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderListCursorDecodingException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderListCursorEncodingException;

@Component
public class CustomerOrderCursorCodec {

    private static final int VERSION = 1;
    private static final String TYPE = "customer-orders";

    private final ObjectMapper objectMapper;

    public CustomerOrderCursorCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String encode(OrderListCursor cursor) {
        byte[] json;
        try {
            json = objectMapper.writeValueAsBytes(
                    new CursorPayload(VERSION, TYPE, cursor.createdAt(), cursor.orderId())
            );
        } catch (JacksonException exception) {
            throw new OrderListCursorEncodingException(exception);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json);
    }

    public OrderListCursor decode(String encodedCursor) {
        if (encodedCursor == null || encodedCursor.isBlank()) {
            throw new InvalidOrderListCursorException();
        }
        byte[] json;
        try {
            json = Base64.getUrlDecoder().decode(encodedCursor);
        } catch (IllegalArgumentException exception) {
            throw new InvalidOrderListCursorException();
        }
        CursorPayload payload;
        try {
            payload = objectMapper.readValue(new String(json, StandardCharsets.UTF_8), CursorPayload.class);
        } catch (JacksonException exception) {
            throw new InvalidOrderListCursorException();
        } catch (RuntimeException exception) {
            throw new OrderListCursorDecodingException(exception);
        }
        if (payload == null || payload.version() != VERSION || !TYPE.equals(payload.type())) {
            throw new InvalidOrderListCursorException();
        }
        return new OrderListCursor(payload.createdAt(), payload.orderId());
    }

    private record CursorPayload(int version, String type, Instant createdAt, String orderId) {
    }
}
