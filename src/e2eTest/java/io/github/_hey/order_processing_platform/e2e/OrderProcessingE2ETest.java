package io.github._hey.order_processing_platform.e2e;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class OrderProcessingE2ETest {

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(500);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);
    private static final String PAYMENT_METHOD = "e2e-payment-method";
    private static final int QUANTITY = 2;
    private static final String BASE_URL = System.getProperty("e2e.baseUrl", "http://localhost:8080")
            .replaceAll("/+$", "");

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build();
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void confirmsOrderAfterInventoryAndPaymentSucceed() throws Exception {
        JsonNode order = createAndAwait("e2e-normal-customer", "e2e-normal-product", "CONFIRMED");
        assertFalse(order.has("cancellationReason"), () -> "Unexpected cancellation reason: " + order);
    }

    @Test
    void cancelsOrderWhenInventoryReservationFails() throws Exception {
        JsonNode order = createAndAwait("e2e-inventory-fail-customer", "e2e-unavailable-product", "CANCELLED");
        assertEquals("INVENTORY_SHORTAGE", order.path("cancellationReason").asText(), order.toString());
    }

    @Test
    void cancelsOrderWhenPaymentConfirmationFails() throws Exception {
        JsonNode order = createAndAwait("e2e-payment-fail", "e2e-normal-product", "CANCELLED");
        assertEquals("PAYMENT_FAILED", order.path("cancellationReason").asText(), order.toString());
    }

    private JsonNode createAndAwait(String customerId, String productId, String expectedStatus) throws Exception {
        String body = """
                {"customerId":"%s","paymentMethodId":"%s",
                 "orderLines":[{"productId":"%s","quantity":%d}]}
                """.formatted(customerId, PAYMENT_METHOD, productId, QUANTITY);
        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE_URL + "/orders"))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        JsonNode created = sendJson(request, 201, "Create order for " + customerId);
        String orderId = created.path("orderId").asText();
        assertFalse(orderId.isBlank(), () -> "Missing orderId: " + created);
        assertDoesNotThrow(() -> UUID.fromString(orderId), "Invalid orderId: " + created);
        assertEquals("AWAITING_INVENTORY_RESERVATION", created.path("status").asText(), created.toString());

        JsonNode order = awaitStatus(customerId, orderId, expectedStatus);
        String diagnostic = "orderId=" + orderId + ", response=" + order;
        assertEquals(orderId, order.path("orderId").asText(), diagnostic);
        assertEquals(PAYMENT_METHOD, order.path("paymentMethodId").asText(), diagnostic);
        JsonNode lines = order.path("orderLines");
        assertTrue(lines.isArray(), diagnostic);
        assertEquals(1, lines.size(), diagnostic);
        assertEquals(productId, lines.get(0).path("productId").asText(), diagnostic);
        assertTrue(lines.get(0).path("quantity").isIntegralNumber(), diagnostic);
        assertEquals(QUANTITY, lines.get(0).path("quantity").asInt(), diagnostic);
        assertDoesNotThrow(() -> Instant.parse(order.path("statusChangedAt").asText()), diagnostic);
        return order;
    }

    private JsonNode awaitStatus(String customerId, String orderId, String expectedStatus) throws Exception {
        long deadline = System.nanoTime() + POLL_TIMEOUT.toNanos();
        JsonNode lastOrder = null;
        while (true) {
            long remaining = deadline - System.nanoTime();
            String diagnostic = "orderId=" + orderId + ", expectedStatus=" + expectedStatus
                    + ", lastResponse=" + lastOrder;
            if (remaining <= 0) {
                return fail("Polling timed out after " + POLL_TIMEOUT + ": " + diagnostic);
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(BASE_URL + "/customers/" + customerId
                            + "/orders/" + orderId))
                    .timeout(Duration.ofNanos(Math.min(remaining, REQUEST_TIMEOUT.toNanos())))
                    .header("Accept", "application/json").GET().build();
            lastOrder = sendJson(request, 200, diagnostic);
            String status = lastOrder.path("status").asText();
            if (expectedStatus.equals(status)) {
                return lastOrder;
            }
            if ("CONFIRMED".equals(status) || "CANCELLED".equals(status)) {
                return fail("Unexpected terminal state: orderId=" + orderId + ", expectedStatus="
                        + expectedStatus + ", lastResponse=" + lastOrder);
            }
            remaining = deadline - System.nanoTime();
            if (remaining > 0) {
                // Pause between repeated GETs; every response is checked immediately.
                Thread.sleep(Duration.ofNanos(Math.min(remaining, POLL_INTERVAL.toNanos())));
            }
        }
    }

    private JsonNode sendJson(HttpRequest request, int expectedCode, String diagnostic) throws Exception {
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new AssertionError("HTTP request failed: " + request.uri() + ", " + diagnostic, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw exception;
        }
        String detail = diagnostic + ", HTTP=" + response.statusCode() + ", body=" + response.body();
        assertEquals(expectedCode, response.statusCode(), detail);
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"), detail);
        try {
            return json.readTree(response.body());
        } catch (RuntimeException exception) {
            throw new AssertionError("Invalid JSON: " + detail, exception);
        }
    }
}
