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

class CustomerOrderCursorCodecTest {

    private final JsonMapper objectMapper = JsonMapper.builder().build();
    private final CustomerOrderCursorCodec codec = new CustomerOrderCursorCodec(objectMapper);

    @Test
    void encodesCustomerOrderCursorAsVersionedBase64UrlJson() throws Exception {
        OrderListCursor cursor = new OrderListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        );

        String encoded = codec.encode(cursor);

        Map<String, Object> payload = objectMapper.readValue(
                new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8),
                new TypeReference<Map<String, Object>>() { }
        );
        assertThat(payload).containsEntry("version", 1);
        assertThat(payload).containsEntry("type", "customer-orders");
        assertThat(payload).containsEntry("createdAt", "2026-01-01T00:00:00.123456Z");
        assertThat(payload).containsEntry("orderId", "00000000-0000-0000-0000-000000000001");
    }

    @Test
    void throwsEncodingExceptionWhenJsonSerializationFails() {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        // JacksonException has no public constructor, so use a concrete write-side subtype.
        StreamWriteException cause = new StreamWriteException(null, "serialization failed");
        given(objectMapper.writeValueAsBytes(any())).willThrow(cause);
        CustomerOrderCursorCodec codec = new CustomerOrderCursorCodec(objectMapper);

        assertThatThrownBy(() -> codec.encode(new OrderListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        )))
                .isInstanceOf(OrderListCursorEncodingException.class)
                .hasCause(cause);
    }

    @Test
    void decodesValidCustomerOrderCursor() {
        OrderListCursor cursor = codec.decode(encodeJson("""
                {"version":1,"type":"customer-orders","createdAt":"2026-01-01T00:00:00.123456Z","orderId":"00000000-0000-0000-0000-000000000001"}
                """));

        assertThat(cursor).isEqualTo(new OrderListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        ));
    }

    @Test
    void rejectsNullCursor() {
        assertThatThrownBy(() -> codec.decode(null))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void rejectsBlankCursor() {
        assertThatThrownBy(() -> codec.decode(" "))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void rejectsInvalidBase64UrlCursor() {
        assertThatThrownBy(() -> codec.decode("not valid base64"))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void rejectsCursorWithInvalidJson() {
        assertThatThrownBy(() -> codec.decode(encodeJson("{")))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void throwsDecodingExceptionWhenJsonMappingFailsUnexpectedly() {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        IllegalStateException cause = new IllegalStateException("unexpected mapper failure");
        given(objectMapper.<Object>readValue(anyString(), ArgumentMatchers.<Class<Object>>any()))
                .willThrow(cause);
        CustomerOrderCursorCodec codec = new CustomerOrderCursorCodec(objectMapper);

        assertThatThrownBy(() -> codec.decode(encodeJson("""
                {"version":1,"type":"customer-orders","createdAt":"2026-01-01T00:00:00.123456Z","orderId":"00000000-0000-0000-0000-000000000001"}
                """)))
                .isInstanceOf(OrderListCursorDecodingException.class)
                .hasCause(cause);
    }

    @Test
    void rejectsNullJsonPayload() {
        assertThatThrownBy(() -> codec.decode(encodeJson("null")))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void rejectsCursorWithInvalidVersion() {
        assertThatThrownBy(() -> codec.decode(encodeJson("""
                {"version":2,"type":"customer-orders","createdAt":"2026-01-01T00:00:00.123456Z","orderId":"00000000-0000-0000-0000-000000000001"}
                """)))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void rejectsCursorWithInvalidType() {
        assertThatThrownBy(() -> codec.decode(encodeJson("""
                {"version":1,"type":"operator-orders","createdAt":"2026-01-01T00:00:00.123456Z","orderId":"00000000-0000-0000-0000-000000000001"}
                """)))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    @Test
    void rejectsCursorWithMissingRequiredValue() {
        assertThatThrownBy(() -> codec.decode(encodeJson("""
                {"version":1,"type":"customer-orders","orderId":"00000000-0000-0000-0000-000000000001"}
                """)))
                .isInstanceOf(InvalidOrderListCursorException.class);
    }

    private static String encodeJson(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
