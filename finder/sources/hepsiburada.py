"""Hepsiburada kaynağı."""

from __future__ import annotations

import time

from finder.clients import load_client
from finder.models import Deal
from finder.sources.base import Source

_client = load_client("hepsiburada-api")


class HepsiburadaSource(Source):
    key = "hepsiburada"
    label = "Hepsiburada"
    min_discount = 5.0

    def __init__(self) -> None:
        self.client = _client.HepsiburadaClient()

    def search(self, queries: list[str], pages: int, delay: float, min_discount: float) -> list[Deal]:
        seen: dict[str, Deal] = {}
        for query in queries:
            for page in range(1, pages + 1):
                try:
                    result = self.client.search_products(query, page=page)
                except _client.HepsiburadaError as exc:
                    print(f"[uyari] hepsiburada {query} s.{page}: {exc}")
                    break
                for item in result.items:
                    deal = self._parse(item, query)
                    if deal is None or deal.discount_pct < min_discount:
                        continue
                    current = seen.get(deal.id)
                    if current is None or deal.price < current.price:
                        seen[deal.id] = deal
                if delay:
                    time.sleep(delay)
        return list(seen.values())

    def describe(self, deal: Deal) -> tuple[str, str | None]:
        _, text = self.client.get_product_description(deal.id, deal.url)
        return text or "", None

    @staticmethod
    def _parse(item, query: str) -> Deal | None:
        if item.price is None or not item.original_price or item.original_price <= item.price:
            return None
        return Deal(
            source="hepsiburada",
            id=str(item.sku),
            name=item.name,
            brand=str(item.brand or ""),
            category=str(item.category or ""),
            url=item.link,
            price=item.price,
            old_price=item.original_price,
            discount_pct=round((item.original_price - item.price) / item.original_price * 100, 1),
            images=list(item.images),
            rating=item.rating,
            rating_count=item.rating_count,
            merchant=item.merchant,
            query=query,
        )
