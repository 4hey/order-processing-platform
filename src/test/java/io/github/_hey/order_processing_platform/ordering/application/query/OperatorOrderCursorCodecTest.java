package io.github._hey.order_processing_platform.ordering.application.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.type.TypeReference;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;

class OperatorOrderCursorCodecTest {

    private final OperatorOrderCursorCodec codec = new OperatorOrderCursorCodec(JsonMapper.builder().build());

    @Test
    void encodesOperatorOrderCursorWithOperatorType() throws Exception {
        String encoded = codec.encode(new OrderListCursor(Instant.parse("2026-01-01T00:00:00.123456Z"), "order-001"));
        Map<String, Object> payload = JsonMapper.builder().build().readValue(
                new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8),
                new TypeReference<Map<String, Object>>() { }
        );

        assertThat(payload).containsEntry("type", "operator-orders");
    }

    @Test
    void rejectsCustomerOrderCursor() {
        assertThatThrownBy(() -> codec.decode(encodeJson("customer-orders")))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    private static String encodeJson(String type) {
        String json = "{\"version\":1,\"type\":\"%s\",\"createdAt\":\"2026-01-01T00:00:00Z\",\"orderId\":\"order-001\"}".formatted(type);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
