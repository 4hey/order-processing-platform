package io.github._hey.order_processing_platform.ordering.application.query;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListCursorException;
import io.github._hey.order_processing_platform.ordering.application.exception.InspectionListCursorDecodingException;
import io.github._hey.order_processing_platform.ordering.application.exception.InspectionListCursorEncodingException;

@Component
public class OperatorInspectionCursorCodec {

    private static final int VERSION = 1;
    private static final String TYPE = "operator-inspections";

    private final ObjectMapper objectMapper;

    public OperatorInspectionCursorCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String encode(InspectionListCursor cursor) {
        byte[] json;
        try {
            json = objectMapper.writeValueAsBytes(
                    new CursorPayload(VERSION, TYPE, cursor.detectedAt(), cursor.id())
            );
        } catch (JacksonException exception) {
            throw new InspectionListCursorEncodingException(exception);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json);
    }

    public InspectionListCursor decode(String encodedCursor) {
        if (encodedCursor == null || encodedCursor.isBlank()) {
            throw new InvalidInspectionListCursorException();
        }
        byte[] json;
        try {
            json = Base64.getUrlDecoder().decode(encodedCursor);
        } catch (IllegalArgumentException exception) {
            throw new InvalidInspectionListCursorException();
        }
        CursorPayload payload;
        try {
            payload = objectMapper.readValue(new String(json, StandardCharsets.UTF_8), CursorPayload.class);
        } catch (JacksonException exception) {
            throw new InvalidInspectionListCursorException();
        } catch (RuntimeException exception) {
            throw new InspectionListCursorDecodingException(exception);
        }
        if (payload == null || payload.version() != VERSION || !TYPE.equals(payload.type())) {
            throw new InvalidInspectionListCursorException();
        }
        return new InspectionListCursor(payload.detectedAt(), payload.id());
    }

    private record CursorPayload(int version, String type, Instant detectedAt, String id) {
    }
}
