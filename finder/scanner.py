"""Tüm kaynakları tarar, fiyat geçmişini günceller ve feed + istatistikleri yazar.

Çıktılar (``--out``, varsayılan ``feed``):
  latest.json          — güncel fırsatlar (analiz alanlarıyla)
  stats.json           — kaynak bazlı özet metrikler
  history/<source>/<id>.json — ürün başına fiyat geçmişi ve indirim dönemleri
  state.json           — tüm ürünlerin kalıcı geçmiş kaydı
"""

from __future__ import annotations

import json
import time
from dataclasses import asdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from finder.models import Deal
from finder.sources import SOURCES
from finder.storage import sync_neon

SCHEMA_VERSION = 3
STATS_SCHEMA_VERSION = 1
MAX_HISTORY = 30

DEFAULT_QUERIES = [
    "laptop",
    "cep telefonu",
    "kulaklık",
    "akıllı saat",
    "televizyon",
    "robot süpürge",
    "kahve makinesi",
    "airfryer",
    "spor ayakkabı",
    "mont",
    "çanta",
    "parfüm",
    "oyun konsolu",
    "tablet",
]


def load_state(path: Path) -> dict[str, Any]:
    if not path.is_file():
        return {"products": {}}
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {"products": {}}
    data.setdefault("products", {})
    return data


def write_json(path: Path, data: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def _track_episode(entry: dict[str, Any], deal: Deal, ts: str) -> None:
    """Ürünün doğrulanmış indirim dönemini (episode) aç/kapat."""
    episodes = entry.setdefault("episodes", [])
    active = episodes[-1] if episodes and episodes[-1].get("ended_at") is None else None
    if deal.verified:
        if active is None:
            episodes.append(
                {
                    "started_at": ts,
                    "ended_at": None,
                    "max_discount_pct": deal.discount_pct,
                    "last_seen_at": ts,
                }
            )
        else:
            active["max_discount_pct"] = max(active.get("max_discount_pct") or 0, deal.discount_pct or 0)
            active["last_seen_at"] = ts
    elif active is not None:
        active["ended_at"] = ts
        active["last_seen_at"] = ts


def update_state(state: dict[str, Any], deal: Deal, ts: str) -> dict[str, Any]:
    """Ürünün geçmiş kaydını günceller (fiyat/etiket değiştiyse geçmişe ekler)."""
    entry = state["products"].setdefault(
        deal.key,
        {
            "first_seen": ts,
            "lowest_price": deal.price,
            "highest_price": deal.price,
            "previous_price": None,
            "history": [],
        },
    )
    history = entry.setdefault("history", [])
    last = history[-1] if history else None
    signature = (round(deal.price, 2), round(deal.discount_pct or 0, 1), bool(deal.verified))
    last_signature = (
        (
            round(last.get("price") or 0, 2),
            round(last.get("discount_pct") or 0, 1),
            bool(last.get("verified")),
        )
        if last
        else None
    )
    if signature != last_signature:
        entry["previous_price"] = last.get("price") if last else None
        history.append(
            {
                "at": ts,
                "price": deal.price,
                "old_price": deal.old_price,
                "discount_pct": deal.discount_pct,
                "verified": deal.verified,
                "trust_signals": list(deal.trust_signals),
            }
        )
        entry["history"] = history[-MAX_HISTORY:]
    entry["last_seen"] = ts
    entry["last_price"] = deal.price
    entry["highest_price"] = max(entry.get("highest_price") or deal.price, deal.price)
    if deal.price < (entry.get("lowest_price") or deal.price):
        entry["lowest_price"] = deal.price
    entry["verified"] = deal.verified
    _track_episode(entry, deal, ts)
    return entry


def analyse(entry: dict[str, Any]) -> dict[str, Any]:
    """Bir ürünün geçmişinden özet metrikler çıkarır."""
    history = entry.get("history") or []
    prices = [h.get("price") for h in history if h.get("price") is not None]
    episodes = entry.get("episodes") or []
    discounts = [e.get("max_discount_pct") or 0 for e in episodes]
    return {
        "all_time_low": min(prices) if prices else entry.get("lowest_price"),
        "all_time_high": max(prices) if prices else entry.get("highest_price"),
        "avg_price": round(sum(prices) / len(prices), 2) if prices else None,
        "price_changes": len(history),
        "discount_count": len(episodes),
        "active_discount": bool(episodes and episodes[-1].get("ended_at") is None),
        "avg_discount_pct": round(sum(discounts) / len(discounts), 1) if discounts else 0,
        "max_discount_pct": max(discounts) if discounts else 0,
        "last_discount_at": episodes[-1].get("started_at") if episodes else None,
    }


def _collect(
    source,
    queries: list[str],
    pages: int,
    delay: float,
    min_discount: float,
    max_descriptions: int,
    state: dict[str, Any],
    ts: str,
) -> list[Deal]:
    found = source.search(queries, pages, delay, min_discount)
    ordered = sorted(found, key=lambda d: (not d.verified, -(d.discount_pct or 0)))
    described = 0
    for deal in ordered:
        entry = update_state(state, deal, ts)
        if "description_fetched" not in entry and described < max_descriptions:
            try:
                text, iframe = source.describe(deal)
                entry["description"] = text
                entry["description_iframe"] = iframe
                entry["description_fetched"] = True
                described += 1
            except Exception as exc:  # açıklama hatası taramayı bozmasın
                print(f"[uyari] aciklama {deal.key}: {exc}")
            time.sleep(0.1)
        deal.description = entry.get("description", "")
        deal.description_iframe = entry.get("description_iframe")
    return ordered


STALE_MAX_HOURS = 168.0


def _carry_forward(previous: Path, empty_sources: list[str], ts: str) -> list[dict[str, Any]]:
    """Taranamayan (engellenen) kaynakların son bilinen fırsatlarını korur."""
    if not empty_sources or not previous.is_file():
        return []
    try:
        data = json.loads(previous.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return []
    now = datetime.fromisoformat(ts)
    carried = []
    for row in data.get("deals", []):
        if row.get("source") not in empty_sources:
            continue
        stale_since = row.get("stale_since") or data.get("generated_at") or ts
        try:
            age_hours = (now - datetime.fromisoformat(stale_since)).total_seconds() / 3600
        except ValueError:
            continue
        if age_hours > STALE_MAX_HOURS:
            continue
        row = dict(row)
        row["stale"] = True
        row["stale_since"] = stale_since
        carried.append(row)
    return carried


def build_feed(
    deals: list[Deal],
    state: dict[str, Any],
    ts: str,
    source_keys: list[str],
    carried: list[dict[str, Any]] | None = None,
) -> dict[str, Any]:
    rows: list[dict[str, Any]] = []
    for deal in deals:
        entry = state["products"].get(deal.key, {})
        row = asdict(deal)
        row.update(
            {
                "verified": deal.verified,
                "first_seen": entry.get("first_seen"),
                "lowest_price": entry.get("lowest_price"),
                "highest_price": entry.get("highest_price"),
                "previous_price": entry.get("previous_price"),
                "history": entry.get("history", []),
                "episodes": entry.get("episodes", []),
                "analysis": analyse(entry),
            }
        )
        rows.append(row)

    rows.extend(carried or [])
    rows.sort(key=lambda r: (r["source"], not r["verified"], -(r["discount_pct"] or 0)))
    by_source = {
        key: {
            "deal_count": sum(1 for r in rows if r["source"] == key),
            "verified_count": sum(1 for r in rows if r["source"] == key and r["verified"]),
        }
        for key in source_keys
    }
    return {
        "schema_version": SCHEMA_VERSION,
        "generated_at": ts,
        "sources": source_keys,
        "stats": {
            "deal_count": len(rows),
            "verified_count": sum(1 for r in rows if r["verified"]),
            "by_source": by_source,
        },
        "deals": rows,
    }


def _avg(values: list[float]) -> float | None:
    return round(sum(values) / len(values), 1) if values else None


def build_stats(rows: list[dict[str, Any]], state: dict[str, Any], ts: str, source_keys: list[str]) -> dict[str, Any]:
    """Kaynak bazlı özet istatistikler (``stats.json``)."""
    discounts = [r["discount_pct"] for r in rows if r.get("discount_pct") is not None]
    by_source: dict[str, Any] = {}
    for key in source_keys:
        src_rows = [r for r in rows if r["source"] == key]
        src_discounts = [r["discount_pct"] for r in src_rows if r.get("discount_pct") is not None]
        by_source[key] = {
            "deals": len(src_rows),
            "verified": sum(1 for r in src_rows if r["verified"]),
            "avg_discount_pct": _avg(src_discounts),
            "max_discount_pct": max(src_discounts) if src_discounts else None,
            "average_rating": _avg([r["rating"] for r in src_rows if r.get("rating") is not None]),
        }

    top = sorted(rows, key=lambda r: r.get("discount_pct") or 0, reverse=True)[:10]
    drops = [
        r
        for r in rows
        if r.get("previous_price") is not None and r["previous_price"] > r["price"]
    ]
    return {
        "schema_version": STATS_SCHEMA_VERSION,
        "generated_at": ts,
        "sources": source_keys,
        "totals": {
            "deal_count": len(rows),
            "verified_count": sum(1 for r in rows if r["verified"]),
            "products_tracked": len(state.get("products", {})),
            "avg_discount_pct": _avg(discounts),
            "price_drop_count": len(drops),
        },
        "by_source": by_source,
        "top_discounts": [
            {
                "source": r["source"],
                "id": r["id"],
                "name": r["name"],
                "price": r["price"],
                "old_price": r["old_price"],
                "discount_pct": r["discount_pct"],
                "url": r["url"],
            }
            for r in top
        ],
        "price_drops": [
            {
                "source": r["source"],
                "id": r["id"],
                "name": r["name"],
                "price": r["price"],
                "previous_price": r["previous_price"],
                "discount_pct": r["discount_pct"],
                "url": r["url"],
            }
            for r in drops
        ],
    }


def write_history_files(outdir: Path, rows: list[dict[str, Any]], state: dict[str, Any]) -> None:
    """Ürün başına fiyat geçmişi dosyalarını yazar: ``history/<source>/<id>.json``."""
    base = outdir / "history"
    for row in rows:
        entry = state["products"].get(f"{row['source']}:{row['id']}", {})
        payload = {
            "source": row["source"],
            "id": row["id"],
            "name": row["name"],
            "url": row["url"],
            "history": entry.get("history", []),
            "episodes": entry.get("episodes", []),
            "analysis": row.get("analysis"),
        }
        write_json(base / row["source"] / f"{row['id']}.json", payload)


def scan_all(
    source_keys: list[str],
    queries: list[str] | None,
    pages: int,
    delay: float,
    min_discount: float | None,
    max_descriptions: int,
    outdir: Path,
) -> dict[str, Any]:
    """Kaynakları sırayla tarar; ``outdir/latest.json`` ve ``state.json`` yazar."""
    ts = datetime.now(timezone.utc).isoformat(timespec="seconds")
    state = load_state(outdir / "state.json")

    deals: list[Deal] = []
    empty_sources: list[str] = []
    for key in source_keys:
        source = SOURCES[key]()
        threshold = source.min_discount if min_discount is None else min_discount
        source_queries = queries or source.default_queries or DEFAULT_QUERIES
        print(f"[{key}] taraniyor (esik >= %{threshold})...")
        found = _collect(source, source_queries, pages, delay, threshold, max_descriptions, state, ts)
        if not found:
            empty_sources.append(key)
        deals.extend(found)

    carried = _carry_forward(outdir / "latest.json", empty_sources, ts)
    if carried:
        print(f"[bilgi] {len(carried)} firsat onceki taramadan korundu: {', '.join(empty_sources)}")
    feed = build_feed(deals, state, ts, source_keys, carried)
    stats = build_stats(feed["deals"], state, ts, source_keys)
    write_json(outdir / "latest.json", feed)
    write_json(outdir / "stats.json", stats)
    write_history_files(outdir, feed["deals"], state)
    write_json(outdir / "state.json", state)
    sync_neon(state, feed, stats)
    return feed
