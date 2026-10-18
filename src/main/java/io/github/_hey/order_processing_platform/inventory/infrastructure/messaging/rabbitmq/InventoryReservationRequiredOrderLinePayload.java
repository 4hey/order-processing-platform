package io.github._hey.order_processing_platform.inventory.infrastructure.messaging.rabbitmq;

record InventoryReservationRequiredOrderLinePayload(String productId, int quantity) {
}
