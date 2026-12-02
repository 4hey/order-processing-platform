CREATE TABLE orders (
    order_id VARCHAR(100) PRIMARY KEY,
    customer_id VARCHAR(100) NOT NULL,
    payment_method_id VARCHAR(100) NOT NULL,
    status VARCHAR(50) NOT NULL,
    cancellation_reason VARCHAR(50),
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    status_changed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    confirmed_at TIMESTAMP(6) WITH TIME ZONE,
    cancelled_at TIMESTAMP(6) WITH TIME ZONE,
    version BIGINT NOT NULL,
    CONSTRAINT chk_orders_status CHECK (
        status IN (
            'RECEIVED',
            'AWAITING_INVENTORY_RESERVATION',
            'AWAITING_PAYMENT_CONFIRMATION',
            'CONFIRMED',
            'CANCELLED'
        )
    ),
    CONSTRAINT chk_orders_cancellation_reason CHECK (
        (status = 'CANCELLED' AND cancellation_reason IS NOT NULL)
        OR (status <> 'CANCELLED' AND cancellation_reason IS NULL)
    ),
    CONSTRAINT chk_orders_confirmed_at CHECK (
        (status = 'CONFIRMED' AND confirmed_at IS NOT NULL)
        OR (status <> 'CONFIRMED' AND confirmed_at IS NULL)
    ),
    CONSTRAINT chk_orders_cancelled_at CHECK (
        (status = 'CANCELLED' AND cancelled_at IS NOT NULL)
        OR (status <> 'CANCELLED' AND cancelled_at IS NULL)
    )
);

CREATE INDEX idx_orders_status_status_changed_at
    ON orders (status, status_changed_at);

CREATE INDEX idx_orders_customer_created_id
    ON orders (customer_id, created_at DESC, order_id DESC);

CREATE INDEX idx_orders_incomplete_created_id
    ON orders (created_at ASC, order_id ASC)
    WHERE status IN ('RECEIVED', 'AWAITING_INVENTORY_RESERVATION', 'AWAITING_PAYMENT_CONFIRMATION');

CREATE TABLE order_lines (
    order_id VARCHAR(100) NOT NULL,
    line_no INTEGER NOT NULL,
    product_id VARCHAR(100) NOT NULL,
    quantity INTEGER NOT NULL,
    PRIMARY KEY (order_id, line_no),
    CONSTRAINT fk_order_lines_orders FOREIGN KEY (order_id)
        REFERENCES orders (order_id)
        ON DELETE CASCADE,
    CONSTRAINT uq_order_lines_order_product UNIQUE (order_id, product_id),
    CONSTRAINT chk_order_lines_quantity CHECK (quantity >= 1)
);

CREATE TABLE outbox_messages (
    id VARCHAR(100) PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    exchange VARCHAR(100) NOT NULL,
    routing_key VARCHAR(255) NOT NULL,
    status VARCHAR(50) NOT NULL,
    occurred_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    processing_started_at TIMESTAMP(6) WITH TIME ZONE,
    processing_token VARCHAR(100),
    published_at TIMESTAMP(6) WITH TIME ZONE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    publish_failure_count INTEGER NOT NULL,
    last_error TEXT,
    CONSTRAINT chk_outbox_messages_status CHECK (
        status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED')
    ),
    CONSTRAINT chk_outbox_messages_processing_state CHECK (
        (
            status = 'PROCESSING'
            AND processing_started_at IS NOT NULL
            AND processing_token IS NOT NULL
        )
        OR (
            status <> 'PROCESSING'
            AND processing_started_at IS NULL
            AND processing_token IS NULL
        )
    ),
    CONSTRAINT chk_outbox_messages_publish_failure_count CHECK (publish_failure_count >= 0)
);

CREATE INDEX idx_outbox_messages_status_created_at
    ON outbox_messages (status, created_at);

CREATE INDEX idx_outbox_messages_status_processing_started_at
    ON outbox_messages (status, processing_started_at);

CREATE INDEX idx_outbox_messages_aggregate
    ON outbox_messages (aggregate_type, aggregate_id);
