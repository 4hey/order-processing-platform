CREATE TABLE order_inspection_views (
    id VARCHAR(100) PRIMARY KEY,
    order_id VARCHAR(100),
    order_status VARCHAR(50),
    issue_type VARCHAR(100) NOT NULL,
    issue_key VARCHAR(255) NOT NULL,
    issue_reason TEXT NOT NULL,
    event_type VARCHAR(100),
    outbox_message_id VARCHAR(100),
    message_id VARCHAR(100),
    consumer_name VARCHAR(100),
    publish_failure_count INTEGER,
    last_error TEXT,
    detected_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    suggested_action TEXT,
    resolved BOOLEAN NOT NULL,
    resolved_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT chk_order_inspection_views_issue_type CHECK (
        issue_type IN (
            'OUTBOX_PUBLISH_FAILED',
            'CONFLICTING_MESSAGE',
            'INVALID_MESSAGE',
            'STUCK_ORDER'
        )
    ),
    CONSTRAINT chk_order_inspection_views_resolved_at CHECK (
        (resolved = TRUE AND resolved_at IS NOT NULL)
        OR (resolved = FALSE AND resolved_at IS NULL)
    ),
    CONSTRAINT chk_order_inspection_views_publish_failure_count CHECK (
        publish_failure_count IS NULL OR publish_failure_count >= 0
    )
);

CREATE INDEX idx_order_inspection_views_resolved_detected_at
    ON order_inspection_views (resolved, detected_at);

CREATE INDEX idx_order_inspection_views_order_detected_at
    ON order_inspection_views (order_id, detected_at);

CREATE INDEX idx_inspection_unresolved_order
    ON order_inspection_views (order_id)
    WHERE resolved = FALSE;

CREATE INDEX idx_order_inspection_views_issue_type_resolved
    ON order_inspection_views (issue_type, resolved);

CREATE UNIQUE INDEX uq_order_inspection_views_unresolved_issue
    ON order_inspection_views (issue_type, issue_key)
    WHERE resolved = FALSE;

CREATE INDEX idx_inspection_unresolved_detected_id
    ON order_inspection_views (detected_at ASC, id ASC)
    WHERE resolved = false;
