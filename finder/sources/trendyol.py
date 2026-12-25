"""Trendyol kaynağı."""

from __future__ import annotations

import re
import time
from typing import Any, Mapping

from finder.clients import load_client
from finder.models import Deal
from finder.sources.base import Source
from finder.text import extract_description

_client = load_client("trendyol-api")

LOWEST_WINDOW_RE = re.compile(r"Son (\d+) Günün En Düşük Fiyatı")
TRUST_TAGS = {
    "Geçen Yıldan Düşük Fiyatlar",
    "Bugün Fiyatı Düşenler",
    "Süper Fırsat Ürünü",
    "Büyük Fırsat Ürünü",
}


def _num(value: Any) -> float | None:
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


class TrendyolSource(Source):
    key = "trendyol"
    label = "Trendyol"
    min_discount = 10.0

    def __init__(self) -> None:
        self.client = _client.TrendyolClient()

    def search(self, queries: list[str], pages: int, delay: float, min_discount: float) -> list[Deal]:
        seen: dict[str, Deal] = {}
        for query in queries:
            for page in range(1, pages + 1):
                try:
                    result = self.client.search_products(query, page=page)
                except _client.TrendyolAPIError as exc:
                    print(f"[uyari] trendyol {query} s.{page}: {exc}")
                    break
                for product in result.get("products") or []:
                    deal = self._parse(product, query)
                    if deal is None or deal.discount_pct < min_discount:
                        continue
                    current = seen.get(deal.id)
                    if current is None or deal.price < current.price:
                        seen[deal.id] = deal
                if delay:
                    time.sleep(delay)
        return list(seen.values())

    def describe(self, deal: Deal) -> tuple[str, str | None]:
        payload = self.client.get_product_description(deal.id)
        return extract_description((payload or {}).get("content") or "")

    def _parse(self, product: Mapping[str, Any], query: str) -> Deal | None:
        price = ((product.get("price") or {}).get("sanitizedPrice")) or {}
        final = _num((price.get("finalPrice") or {}).get("value"))
        strike = price.get("strikeThroughPrice") or {}
        old = _num(strike.get("value"))
        if final is None or not old or old <= final:
            return None

        tags = [t.get("displayName") for t in (product.get("tagDetails") or []) if t.get("displayName")]
        labels = product.get("labels") or {}
        lowest_window = None
        for tag in tags:
            match = LOWEST_WINDOW_RE.search(tag)
            if match:
                lowest_window = int(match.group(1))
                break
        if lowest_window is None:
            for label in labels.get("topLabels") or []:
                if label.get("type") == "lowest_price_duration":
                    lowest_window = int((label.get("label") or {}).get("value") or 0) or None

        signals = [tag for tag in tags if tag in TRUST_TAGS or LOWEST_WINDOW_RE.search(tag)]
        if labels.get("dealBadge"):
            signals.append(str(labels["dealBadge"]))

        title = product.get("title") or {}
        rating = product.get("rating") or {}
        media = product.get("media") or {}
        images = [str(url) for url in (media.get("images") or []) if url]
        if not images and media.get("image"):
            images = [str(media["image"])]
        url = str(product.get("url") or "")
        return Deal(
            source=self.key,
            id=str(product.get("contentId") or product.get("id") or ""),
            name=str(title.get("name") or ""),
            brand=str(title.get("brand") or ""),
            category=str((product.get("category") or {}).get("name") or ""),
            url=url if url.startswith("http") else "https://www.trendyol.com" + url,
            price=final,
            old_price=old,
            discount_pct=round((old - final) / old * 100, 1),
            images=images,
            rating=_num(rating.get("average")),
            rating_count=int(rating.get("totalCount") or 0),
            merchant=str(product.get("merchantId")) if product.get("merchantId") is not None else None,
            trust_signals=signals,
            lowest_window=lowest_window,
            sponsored="sponsored" in tags,
            query=query,
        )
