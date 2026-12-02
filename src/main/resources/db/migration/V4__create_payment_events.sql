CREATE TABLE payment_events (
    event_id UUID PRIMARY KEY,

    order_id UUID NOT NULL
        REFERENCES orders (id),

    outcome VARCHAR(20) NOT NULL
        CHECK (outcome IN ('SUCCESS', 'FAILURE')),

    received_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_payment_events_order
    ON payment_events (order_id);