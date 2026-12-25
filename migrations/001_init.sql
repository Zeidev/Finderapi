-- Neon / Postgres şeması: pazaryeri ürünleri, fiyat geçmişi ve indirim dönemleri.
-- Uygulama: `python -m finder.migrate` (NEON_DATABASE_URL ortam değişkeni gerekir).

CREATE TABLE IF NOT EXISTS products (
    source          TEXT NOT NULL,
    product_id      TEXT NOT NULL,
    name            TEXT NOT NULL,
    brand           TEXT,
    category        TEXT,
    url             TEXT,
    first_seen      TIMESTAMPTZ,
    last_seen       TIMESTAMPTZ,
    last_price      NUMERIC(12, 2),
    lowest_price    NUMERIC(12, 2),
    highest_price   NUMERIC(12, 2),
    verified        BOOLEAN NOT NULL DEFAULT FALSE,
    rating          NUMERIC(3, 2),
    rating_count    INTEGER NOT NULL DEFAULT 0,
    merchant        TEXT,
    images          JSONB NOT NULL DEFAULT '[]'::jsonb,
    description     TEXT,
    PRIMARY KEY (source, product_id)
);

CREATE TABLE IF NOT EXISTS price_history (
    id              BIGSERIAL PRIMARY KEY,
    source          TEXT NOT NULL,
    product_id      TEXT NOT NULL,
    observed_at     TIMESTAMPTZ NOT NULL,
    price           NUMERIC(12, 2) NOT NULL,
    old_price       NUMERIC(12, 2),
    discount_pct    NUMERIC(5, 1),
    verified        BOOLEAN NOT NULL DEFAULT FALSE,
    trust_signals   JSONB NOT NULL DEFAULT '[]'::jsonb,
    UNIQUE (source, product_id, observed_at)
);

CREATE INDEX IF NOT EXISTS idx_price_history_product
    ON price_history (source, product_id, observed_at DESC);

CREATE TABLE IF NOT EXISTS deal_episodes (
    id                  BIGSERIAL PRIMARY KEY,
    source              TEXT NOT NULL,
    product_id          TEXT NOT NULL,
    started_at          TIMESTAMPTZ NOT NULL,
    ended_at            TIMESTAMPTZ,
    max_discount_pct    NUMERIC(5, 1),
    last_seen_at        TIMESTAMPTZ,
    UNIQUE (source, product_id, started_at)
);

CREATE INDEX IF NOT EXISTS idx_deal_episodes_product
    ON deal_episodes (source, product_id, started_at DESC);

CREATE TABLE IF NOT EXISTS scan_runs (
    id                  BIGSERIAL PRIMARY KEY,
    generated_at        TIMESTAMPTZ NOT NULL UNIQUE,
    sources             JSONB NOT NULL DEFAULT '[]'::jsonb,
    deal_count          INTEGER NOT NULL DEFAULT 0,
    verified_count      INTEGER NOT NULL DEFAULT 0,
    products_tracked    INTEGER NOT NULL DEFAULT 0,
    avg_discount_pct    NUMERIC(5, 1),
    price_drop_count    INTEGER NOT NULL DEFAULT 0
);

CREATE OR REPLACE VIEW product_stats AS
SELECT
    p.source,
    p.product_id,
    p.name,
    p.brand,
    p.last_price,
    p.lowest_price,
    p.highest_price,
    COUNT(h.id)::INTEGER AS price_points,
    MIN(h.price) AS history_min,
    ROUND(AVG(h.price), 2) AS history_avg,
    MAX(h.discount_pct) AS max_discount_pct
FROM products p
LEFT JOIN price_history h ON h.source = p.source AND h.product_id = p.product_id
GROUP BY p.source, p.product_id, p.name, p.brand, p.last_price, p.lowest_price, p.highest_price;
