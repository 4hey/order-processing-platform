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

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.InspectionListCursorDecodingException;
import io.github._hey.order_processing_platform.ordering.application.exception.InspectionListCursorEncodingException;

class OperatorInspectionCursorCodecTest {

    private final JsonMapper objectMapper = JsonMapper.builder().build();
    private final OperatorInspectionCursorCodec codec = new OperatorInspectionCursorCodec(objectMapper);

    @Test
    void encodesCursorAsVersionedBase64UrlJson() throws Exception {
        InspectionListCursor cursor = new InspectionListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        );

        String encoded = codec.encode(cursor);

        Map<String, Object> payload = objectMapper.readValue(
                new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8),
                new TypeReference<Map<String, Object>>() { }
        );
        assertThat(payload).containsEntry("version", 1);
        assertThat(payload).containsEntry("type", "operator-inspections");
        assertThat(payload).containsEntry("detectedAt", "2026-01-01T00:00:00.123456Z");
        assertThat(payload).containsEntry("id", "00000000-0000-0000-0000-000000000001");
    }

    @Test
    void throwsEncodingExceptionWhenJsonSerializationFails() {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        // JacksonException has no public constructor, so use a concrete write-side subtype.
        StreamWriteException cause = new StreamWriteException(null, "serialization failed");
        given(objectMapper.writeValueAsBytes(any())).willThrow(cause);
        OperatorInspectionCursorCodec codec = new OperatorInspectionCursorCodec(objectMapper);

        assertThatThrownBy(() -> codec.encode(new InspectionListCursor(Instant.EPOCH, "issue-001")))
                .isInstanceOf(InspectionListCursorEncodingException.class)
                .hasCause(cause);
    }

    @Test
    void decodesValidCursorAndPreservesMicroseconds() {
        InspectionListCursor cursor = codec.decode(encodeJson(payload("operator-inspections")));

        assertThat(cursor).isEqualTo(new InspectionListCursor(
                Instant.parse("2026-01-01T00:00:00.123456Z"), "00000000-0000-0000-0000-000000000001"
        ));
    }

    @Test
    void rejectsNullBlankInvalidBase64AndInvalidJson() {
        assertThatThrownBy(() -> codec.decode(null)).isInstanceOf(InvalidInspectionListCursorException.class);
        assertThatThrownBy(() -> codec.decode(" ")).isInstanceOf(InvalidInspectionListCursorException.class);
        assertThatThrownBy(() -> codec.decode("not valid base64")).isInstanceOf(InvalidInspectionListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson("{"))).isInstanceOf(InvalidInspectionListCursorException.class);
    }

    @Test
    void throwsDecodingExceptionWhenJsonMappingFailsUnexpectedly() {
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        IllegalStateException cause = new IllegalStateException("unexpected mapper failure");
        given(objectMapper.<Object>readValue(anyString(), ArgumentMatchers.<Class<Object>>any())).willThrow(cause);
        OperatorInspectionCursorCodec codec = new OperatorInspectionCursorCodec(objectMapper);

        assertThatThrownBy(() -> codec.decode(encodeJson(payload("operator-inspections"))))
                .isInstanceOf(InspectionListCursorDecodingException.class)
                .hasCause(cause);
    }

    @Test
    void rejectsNullPayloadInvalidVersionInvalidTypeAndMissingRequiredValue() {
        assertThatThrownBy(() -> codec.decode(encodeJson("null"))).isInstanceOf(InvalidInspectionListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson(payload("operator-inspections").replace("\"version\":1", "\"version\":2"))))
                .isInstanceOf(InvalidInspectionListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson(payload("other-orders"))))
                .isInstanceOf(InvalidInspectionListCursorException.class);
        assertThatThrownBy(() -> codec.decode(encodeJson("""
                {"version":1,"type":"operator-inspections","id":"00000000-0000-0000-0000-000000000001"}
                """))).isInstanceOf(InvalidInspectionListCursorException.class);
    }

    private static String payload(String type) {
        return "{\"version\":1,\"type\":\"%s\",\"detectedAt\":\"2026-01-01T00:00:00.123456Z\",\"id\":\"00000000-0000-0000-0000-000000000001\"}".formatted(type);
    }

    private static String encodeJson(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
