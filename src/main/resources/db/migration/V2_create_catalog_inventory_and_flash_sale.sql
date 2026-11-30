CREATE TABLE products (
    id UUID PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(1000),
    regular_price NUMERIC(12, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_products_regular_price_positive
        CHECK (regular_price > 0)
);

CREATE TABLE inventory (
    product_id UUID PRIMARY KEY,
    available_quantity INTEGER NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_inventory_product
        FOREIGN KEY (product_id)
        REFERENCES products (id),

    CONSTRAINT ck_inventory_available_quantity_non_negative
        CHECK (available_quantity >= 0)
);

CREATE TABLE flash_sales (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    sale_price NUMERIC(12, 2) NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_flash_sales_product
        FOREIGN KEY (product_id)
        REFERENCES products (id),

    CONSTRAINT ck_flash_sales_sale_price_positive
        CHECK (sale_price > 0),

    CONSTRAINT ck_flash_sales_valid_window
        CHECK (ends_at > starts_at)
);

CREATE INDEX idx_flash_sales_product_id
    ON flash_sales (product_id);

CREATE INDEX idx_flash_sales_time_window
    ON flash_sales (starts_at, ends_at);