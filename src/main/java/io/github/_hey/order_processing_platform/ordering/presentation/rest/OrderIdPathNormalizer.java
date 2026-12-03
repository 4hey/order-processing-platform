package io.github._hey.order_processing_platform.ordering.presentation.rest;

import java.util.UUID;

final class OrderIdPathNormalizer {

    private OrderIdPathNormalizer() {
    }

    static String normalize(String orderId) {
        try {
            UUID uuid = UUID.fromString(orderId);
            if (!uuid.toString().equalsIgnoreCase(orderId)) {
                throw new IllegalArgumentException();
            }
            return uuid.toString();
        } catch (IllegalArgumentException exception) {
            throw new InvalidRequestParameterException("orderId must be a valid UUID");
        }
    }
}
