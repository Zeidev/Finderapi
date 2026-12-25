"""Neon (Postgres) senkronizasyonu — isteğe bağlı.

``NEON_DATABASE_URL`` ortam değişkeni tanımlıysa tarama sonuçları Neon'a
yazılır; tanımlı değilse sessizce atlanır. DB hatası taramayı ve JSON
çıktılarını bozmaz (JSON her zaman birincil kaynaktır).
"""

from __future__ import annotations

import os
from typing import Any

PRODUCT_UPSERT = """
INSERT INTO products (
    source, product_id, name, brand, category, url, first_seen, last_seen,
    last_price, lowest_price, highest_price, verified, rating, rating_count,
    merchant, images, description
)
VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
ON CONFLICT (source, product_id) DO UPDATE SET
    name = EXCLUDED.name,
    brand = EXCLUDED.brand,
    category = EXCLUDED.category,
    url = EXCLUDED.url,
    last_seen = EXCLUDED.last_seen,
    last_price = EXCLUDED.last_price,
    lowest_price = LEAST(products.lowest_price, EXCLUDED.lowest_price),
    highest_price = GREATEST(products.highest_price, EXCLUDED.highest_price),
    verified = EXCLUDED.verified,
    rating = EXCLUDED.rating,
    rating_count = EXCLUDED.rating_count,
    merchant = EXCLUDED.merchant,
    images = EXCLUDED.images,
    description = EXCLUDED.description
"""

HISTORY_UPSERT = """
INSERT INTO price_history (
    source, product_id, observed_at, price, old_price, discount_pct, verified, trust_signals
)
VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
ON CONFLICT (source, product_id, observed_at) DO NOTHING
"""

EPISODE_UPSERT = """
INSERT INTO deal_episodes (source, product_id, started_at, ended_at, max_discount_pct, last_seen_at)
VALUES (%s, %s, %s, %s, %s, %s)
ON CONFLICT (source, product_id, started_at) DO UPDATE SET
    ended_at = EXCLUDED.ended_at,
    max_discount_pct = GREATEST(deal_episodes.max_discount_pct, EXCLUDED.max_discount_pct),
    last_seen_at = EXCLUDED.last_seen_at
"""

SCAN_RUN_UPSERT = """
INSERT INTO scan_runs (
    generated_at, sources, deal_count, verified_count, products_tracked,
    avg_discount_pct, price_drop_count
)
VALUES (%s, %s, %s, %s, %s, %s, %s)
ON CONFLICT (generated_at) DO UPDATE SET
    sources = EXCLUDED.sources,
    deal_count = EXCLUDED.deal_count,
    verified_count = EXCLUDED.verified_count,
    products_tracked = EXCLUDED.products_tracked,
    avg_discount_pct = EXCLUDED.avg_discount_pct,
    price_drop_count = EXCLUDED.price_drop_count
"""


def neon_url() -> str | None:
    """``NEON_DATABASE_URL`` (yoksa ``DATABASE_URL``) değerini döndürür."""
    return os.getenv("NEON_DATABASE_URL") or os.getenv("DATABASE_URL") or None


def sync_neon(state: dict[str, Any], feed: dict[str, Any], stats: dict[str, Any]) -> bool:
    """Feed'deki ürünleri, fiyat geçmişini, indirim dönemlerini ve run özetini Neon'a yazar."""
    url = neon_url()
    if not url:
        return False
    try:
        import psycopg
        from psycopg.types.json import Jsonb
    except ImportError:
        print("[uyari] psycopg kurulu degil; pip install 'psycopg[binary]' gerekli")
        return False

    generated_at = feed.get("generated_at")
    rows = feed.get("deals") or []
    history_count = 0
    episode_count = 0
    try:
        with psycopg.connect(url) as conn:
            with conn.cursor() as cur:
                for row in rows:
                    cur.execute(
                        PRODUCT_UPSERT,
                        (
                            row["source"],
                            row["id"],
                            row.get("name") or "",
                            row.get("brand") or "",
                            row.get("category") or "",
                            row.get("url") or "",
                            row.get("first_seen"),
                            generated_at,
                            row.get("price"),
                            row.get("lowest_price"),
                            row.get("highest_price"),
                            bool(row.get("verified")),
                            row.get("rating"),
                            row.get("rating_count") or 0,
                            row.get("merchant"),
                            Jsonb(row.get("images") or []),
                            row.get("description") or "",
                        ),
                    )
                    for item in row.get("history") or []:
                        cur.execute(
                            HISTORY_UPSERT,
                            (
                                row["source"],
                                row["id"],
                                item.get("at"),
                                item.get("price"),
                                item.get("old_price"),
                                item.get("discount_pct"),
                                bool(item.get("verified")),
                                Jsonb(item.get("trust_signals") or []),
                            ),
                        )
                        history_count += 1
                    for episode in row.get("episodes") or []:
                        cur.execute(
                            EPISODE_UPSERT,
                            (
                                row["source"],
                                row["id"],
                                episode.get("started_at"),
                                episode.get("ended_at"),
                                episode.get("max_discount_pct"),
                                episode.get("last_seen_at"),
                            ),
                        )
                        episode_count += 1
                totals = stats.get("totals") or {}
                cur.execute(
                    SCAN_RUN_UPSERT,
                    (
                        generated_at,
                        Jsonb(feed.get("sources") or []),
                        totals.get("deal_count") or 0,
                        totals.get("verified_count") or 0,
                        totals.get("products_tracked") or 0,
                        totals.get("avg_discount_pct") or 0,
                        totals.get("price_drop_count") or 0,
                    ),
                )
    except Exception as exc:  # DB hatası taramayı bozmasın
        print(f"[uyari] Neon senkronizasyonu basarisiz: {exc}")
        return False

    print(f"[neon] {len(rows)} urun, {history_count} gecmis, {episode_count} donem senkronize edildi")
    return True
