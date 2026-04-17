-- ─────────────────────────────────────────────────────────────────────────────
-- V1__create_orders_schema.sql
-- Módulo 2 Lab — Schema inicial
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE IF NOT EXISTS orders (
    id          BIGSERIAL PRIMARY KEY,
    customer_id BIGINT       NOT NULL,
    product     VARCHAR(255) NOT NULL,
    amount      NUMERIC(10,2) NOT NULL,
    status      VARCHAR(50)  NOT NULL DEFAULT 'PENDING',
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- Índice para búsquedas por customer
CREATE INDEX IF NOT EXISTS idx_orders_customer_id ON orders(customer_id);
CREATE INDEX IF NOT EXISTS idx_orders_status ON orders(status);

-- Seed data: 1000 órdenes de prueba
INSERT INTO orders (customer_id, product, amount, status)
SELECT
    (random() * 100 + 1)::BIGINT,
    CASE (random() * 4)::INT
        WHEN 0 THEN 'Laptop Pro'
        WHEN 1 THEN 'Wireless Mouse'
        WHEN 2 THEN 'Mechanical Keyboard'
        WHEN 3 THEN 'USB-C Hub'
        ELSE 'Monitor 4K'
    END,
    (random() * 1000 + 10)::NUMERIC(10,2),
    CASE (random() * 3)::INT
        WHEN 0 THEN 'PENDING'
        WHEN 1 THEN 'CONFIRMED'
        ELSE 'SHIPPED'
    END
FROM generate_series(1, 1000);

-- Simular latencia de BD: la función hace un pg_sleep
-- Esto es intencional para el lab — replica I/O lento
CREATE OR REPLACE FUNCTION get_order_with_delay(p_id BIGINT)
RETURNS TABLE(id BIGINT, customer_id BIGINT, product VARCHAR, amount NUMERIC, status VARCHAR, created_at TIMESTAMP,
       updated_at TIMESTAMP)
LANGUAGE plpgsql AS $$
BEGIN
    -- Simula I/O lento: 100ms de delay
    PERFORM pg_sleep(0.1);
    RETURN QUERY
        SELECT o.id, o.customer_id, o.product, o.amount, o.status, o.created_at, o.updated_at
        FROM orders o WHERE o.id = p_id;
END;
$$;
