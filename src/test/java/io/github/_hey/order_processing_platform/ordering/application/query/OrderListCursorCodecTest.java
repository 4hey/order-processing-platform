package io.github._hey.order_processing_platform.ordering.application.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import tools.jackson.core.exc.StreamWriteException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidOrderListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderListCursorDecodingException;
import io.github._hey.order_processing_platform.ordering.application.exception.OrderListCursorEncodingException;

class OrderListCursorCodecTest {

    private final JsonMapper objectMapper = JsonMapper.builder().build();
    private final OrderListCursorCodec codec = new OrderListCursorCodec(objectMapper, "test-orders");

    @Test
    void encodesCursorAsVersionedBase64UrlJson() throws Exception {
        OrderListCursor cursor = new OrderListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        );

        String encoded = codec.encode(cursor);

        Map<String, Object> payload = objectMapper.readValue(
                new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8),
                new TypeReference<Map<String, Object>>() { }
        );
        assertThat(payload).containsEntry("version", 1);
        assertThat(payload).containsEntry("type", "test-orders");
        assertThat(payload).containsEntry("createdAt", "2026-01-01T00:00:00.123456Z");
        assertThat(payload).containsEntry("orderId", "00000000-0000-0000-0000-000000000001");
    }

    @Test
    void throwsEncodingExceptionWhenJsonSerializationFails() {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        // JacksonException has no public constructor, so use a concrete write-side subtype.
        StreamWriteException cause = new StreamWriteException(null, "serialization failed");
        given(objectMapper.writeValueAsBytes(any())).willThrow(cause);
        OrderListCursorCodec codec = new OrderListCursorCodec(objectMapper, "test-orders");

        assertThatThrownBy(() -> codec.encode(new OrderListCursor(Instant.EPOCH, "order-001")))
                .isInstanceOf(OrderListCursorEncodingException.class)
                .hasCause(cause);
    }

    @Test
    void decodesValidCursorAndPreservesMicroseconds() {
        OrderListCursor cursor = codec.decode(encodeJson(payload("test-orders")));

        assertThat(cursor).isEqualTo(new OrderListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        ));
    }

    @Test
    void rejectsNullBlankInvalidBase64AndInvalidJson() {
        assertThatThrownBy(() -> codec.decode(null)).isInstanceOf(InvalidOrderListCursorException.class);
        assertThatThrownBy(() -> codec.decode(" ")).isInstanceOf(InvalidOrderListCursorException.class);
        assertThatThrownBy(() -> codec.decode("not valid base64")).isInstanceOf(InvalidOrderListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson("{"))).isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void throwsDecodingExceptionWhenJsonMappingFailsUnexpectedly() {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        IllegalStateException cause = new IllegalStateException("unexpected mapper failure");
        given(objectMapper.<Object>readValue(anyString(), ArgumentMatchers.<Class<Object>>any())).willThrow(cause);
        OrderListCursorCodec codec = new OrderListCursorCodec(objectMapper, "test-orders");

        assertThatThrownBy(() -> codec.decode(encodeJson(payload("test-orders"))))
                .isInstanceOf(OrderListCursorDecodingException.class)
                .hasCause(cause);
    }

    @Test
    void rejectsNullPayloadInvalidVersionInvalidTypeAndMissingRequiredValue() {
        assertThatThrownBy(() -> codec.decode(encodeJson("null"))).isInstanceOf(InvalidOrderListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson(payload("test-orders").replace("\"version\":1", "\"version\":2"))))
                .isInstanceOf(InvalidOrderListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson(payload("other-orders"))))
                .isInstanceOf(InvalidOrderListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson("""
                {"version":1,"type":"test-orders","orderId":"00000000-0000-0000-0000-000000000001"}
                """))).isInstanceOf(InvalidOrderListCursorException.class);
    }

    private static String payload(String type) {
        return "{\"version\":1,\"type\":\"%s\",\"createdAt\":\"2026-01-01T00:00:00.123456Z\",\"orderId\":\"00000000-0000-0000-0000-000000000001\"}".formatted(type);
    }

    private static String encodeJson(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
