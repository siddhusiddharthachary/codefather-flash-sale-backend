CREATE TABLE orders (
    id UUID PRIMARY KEY,
    flash_sale_id UUID NOT NULL
        REFERENCES flash_sales (id),
    buyer_id UUID NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(12, 2) NOT NULL
        CHECK (unit_price > 0),

    status VARCHAR(30) NOT NULL DEFAULT 'RESERVED',

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    expires_at TIMESTAMPTZ NOT NULL,

    updated_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_orders_buyer_idempotency
        UNIQUE (buyer_id, idempotency_key),

    CONSTRAINT ck_orders_status
        CHECK (
            status IN (
                'RESERVED',
                'PAID',
                'PAYMENT_FAILED',
                'EXPIRED',
                'CANCELLED'
            )
        ),

    CONSTRAINT ck_orders_expiry
        CHECK (expires_at > created_at)
);

CREATE INDEX idx_orders_flash_sale
    ON orders (flash_sale_id);

CREATE INDEX idx_orders_buyer
    ON orders (buyer_id);

CREATE INDEX idx_orders_pending_expiry
    ON orders (expires_at)
    WHERE status = 'RESERVED';