CREATE TABLE processed_messages (
    message_id VARCHAR(100) NOT NULL,
    consumer_name VARCHAR(100) NOT NULL,
    message_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100),
    processed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (message_id, consumer_name)
);

CREATE INDEX idx_processed_messages_aggregate_id
    ON processed_messages (aggregate_id);
