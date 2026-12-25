"""Trendyol'da "gerçekten indirime girmiş" ürünleri tarar ve rapor üretir.

Bir ürünü doğrulanmış indirim saymak için:
  * üzeri çizili eski fiyat (strikeThroughPrice) ve >= MIN_DISCOUNT indirim oranı,
  * ayrıca Trendyol'un fiyat doğrulama sinyallerinden en az biri:
      - "Son N Günün En Düşük Fiyatı" etiketi (N=10/14/30)
      - "Geçen Yıldan Düşük Fiyatlar" / "Bugün Fiyatı Düşenler"
      - "Süper Fırsat Ürünü" / "Büyük Fırsat Ürünü" / super-deal rozeti

Kullanım:
    python discount_report.py                    # varsayılan kategoriler
    python discount_report.py -q laptop -q "cep telefonu" --pages 2
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import time
from dataclasses import asdict, dataclass, field
from datetime import datetime
from pathlib import Path
from typing import Any, Mapping

from api_client import TrendyolAPIError, TrendyolClient

LOWEST_WINDOW_RE = re.compile(r"Son (\d+) Günün En Düşük Fiyatı")
TRUST_TAGS = {
    "Geçen Yıldan Düşük Fiyatlar",
    "Bugün Fiyatı Düşenler",
    "Süper Fırsat Ürünü",
    "Büyük Fırsat Ürünü",
}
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


@dataclass
class Deal:
    content_id: int
    name: str
    brand: str
    category: str
    url: str
    price: float
    old_price: float | None
    discount_pct: float | None
    lowest_window: int | None
    trust_signals: list[str] = field(default_factory=list)
    rating: float | None = None
    rating_count: int = 0
    merchant_id: int | None = None
    sponsored: bool = False
    query: str = ""
    images: list[str] = field(default_factory=list)
    description: str = ""


def _to_float(value: Any) -> float | None:
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def _product_url(product: Mapping[str, Any]) -> str:
    url = str(product.get("url") or "")
    return url if url.startswith("http") else "https://www.trendyol.com" + url


def parse_deal(product: Mapping[str, Any], query: str = "") -> Deal | None:
    """Search sonucundan bir ürünü Deal kaydına çevirir (indirim yoksa None)."""
    price = ((product.get("price") or {}).get("sanitizedPrice")) or {}
    final = _to_float((price.get("finalPrice") or {}).get("value"))
    strike = price.get("strikeThroughPrice") or {}
    old = _to_float(strike.get("value"))
    if final is None or not old or old <= final:
        return None

    tags = [t.get("displayName") for t in (product.get("tagDetails") or []) if t.get("displayName")]
    labels = product.get("labels") or {}
    lowest_window = None
    for tag in tags:
        m = LOWEST_WINDOW_RE.search(tag)
        if m:
            lowest_window = int(m.group(1))
            break
    if lowest_window is None:
        for label in labels.get("topLabels") or []:
            if label.get("type") == "lowest_price_duration":
                lowest_window = int((label.get("label") or {}).get("value") or 0) or None

    signals = [t for t in tags if t in TRUST_TAGS or LOWEST_WINDOW_RE.search(t)]
    if labels.get("dealBadge"):
        signals.append(str(labels["dealBadge"]))

    rating = product.get("rating") or {}
    title = product.get("title") or {}
    media = product.get("media") or {}
    images = [str(u) for u in (media.get("images") or []) if u]
    if not images and media.get("image"):
        images = [str(media["image"])]
    return Deal(
        content_id=int(product.get("contentId") or product.get("id") or 0),
        name=str(title.get("name") or ""),
        brand=str(title.get("brand") or ""),
        category=str((product.get("category") or {}).get("name") or ""),
        url=_product_url(product),
        price=final,
        old_price=old,
        discount_pct=round((old - final) / old * 100, 1),
        lowest_window=lowest_window,
        trust_signals=signals,
        rating=_to_float(rating.get("average")),
        rating_count=int(rating.get("totalCount") or 0),
        merchant_id=product.get("merchantId"),
        sponsored="sponsored" in tags,
        query=query,
        images=images,
    )


def scan(
    client: TrendyolClient,
    queries: list[str],
    pages: int = 1,
    delay: float = 1.2,
    min_discount: float = 10.0,
) -> list[Deal]:
    """Kategorilerde arama yapar, tekilleştirilmiş indirimli ürünleri döndürür."""
    seen: dict[int, Deal] = {}
    for query in queries:
        for page in range(1, pages + 1):
            try:
                result = client.search_products(query, page=page)
            except TrendyolAPIError as exc:
                print(f"[uyarı] {query} s.{page}: {exc}")
                break
            for product in result.get("products") or []:
                deal = parse_deal(product, query)
                if deal is None or deal.discount_pct < min_discount:
                    continue
                current = seen.get(deal.content_id)
                if current is None or deal.price < current.price:
                    seen[deal.content_id] = deal
            if delay:
                time.sleep(delay)
    return list(seen.values())


def is_verified(deal: Deal) -> bool:
    return deal.lowest_window is not None or bool(deal.trust_signals)


def rank(deal: Deal) -> tuple:
    return (is_verified(deal), deal.discount_pct or 0, deal.rating_count)


def _fmt_tl(value: float | None) -> str:
    if value is None:
        return "-"
    return f"{value:,.2f}".replace(",", "X").replace(".", ",").replace("X", ".")


def build_markdown(deals: list[Deal], queries: list[str], min_discount: float, top: int = 20) -> str:
    verified = sorted((d for d in deals if is_verified(d)), key=rank, reverse=True)
    suspicious = sorted((d for d in deals if not is_verified(d)), key=lambda d: d.discount_pct or 0, reverse=True)
    lines = [
        "# Trendyol İndirim Raporu",
        "",
        f"Tarih: {datetime.now().strftime('%Y-%m-%d %H:%M')}",
        f"Taranan kategori: {len(queries)} ({', '.join(queries)})",
        f"İndirimli bulunan ürün: {len(deals)} | doğrulanmış: {len(verified)} | doğrulanamayan: {len(suspicious)}",
        f"Eşik: indirim >= %{min_discount}",
        "",
        "## Yöntem",
        "",
        "Doğrulanmış indirim: üzeri çizili eski fiyat, >= eşik indirim oranı ve ayrıca Trendyol'un kendi fiyat doğrulama sinyali",
        "(Son N Günün En Düşük Fiyatı, Geçen Yıldan Düşük Fiyatlar, Bugün Fiyatı Düşenler, Süper/Büyük Fırsat Ürünü, super-deal).",
        "",
        f"## Doğrulanmış indirimler (ilk {top})",
        "",
        "| Ürün | Marka | Fiyat | Eski fiyat | İndirim | Sinyal | Puan |",
        "| --- | --- | ---: | ---: | ---: | --- | --- |",
    ]
    for d in verified[:top]:
        signal = ", ".join(d.trust_signals) or (f"son {d.lowest_window} günün en düşüğü" if d.lowest_window else "-")
        rating = f"{d.rating:.1f} ({d.rating_count})" if d.rating is not None else "-"
        lines.append(
            f"| [{d.name[:60]}]({d.url}) | {d.brand} | {_fmt_tl(d.price)} TL | {_fmt_tl(d.old_price)} TL | "
            f"%{d.discount_pct} | {signal} | {rating} |"
        )
    lines += [
        "",
        f"## Doğrulanamayan indirimler (ilk {top})",
        "",
        "Bu ürünlerde eski fiyat bilgisi var ama Trendyol'un doğrulama etiketi yok; indirim oranı dikkatle okunmalı.",
        "",
        "| Ürün | Marka | Fiyat | Eski fiyat | İndirim | Puan |",
        "| --- | --- | ---: | ---: | ---: | --- |",
    ]
    for d in suspicious[:top]:
        rating = f"{d.rating:.1f} ({d.rating_count})" if d.rating is not None else "-"
        lines.append(
            f"| [{d.name[:60]}]({d.url}) | {d.brand} | {_fmt_tl(d.price)} TL | {_fmt_tl(d.old_price)} TL | "
            f"%{d.discount_pct} | {rating} |"
        )
    return "\n".join(lines) + "\n"


def write_outputs(deals: list[Deal], queries: list[str], outdir: Path, min_discount: float, top: int) -> None:
    outdir.mkdir(parents=True, exist_ok=True)
    (outdir / "report.md").write_text(build_markdown(deals, queries, min_discount, top), encoding="utf-8")
    ordered = sorted(deals, key=rank, reverse=True)
    json_rows = [{**asdict(d), "verified": is_verified(d)} for d in ordered]
    (outdir / "deals.json").write_text(json.dumps(json_rows, ensure_ascii=False, indent=2), encoding="utf-8")
    csv_rows = [
        {**row, "trust_signals": ", ".join(row["trust_signals"]), "images": " | ".join(row["images"])}
        for row in json_rows
    ]
    with (outdir / "deals.csv").open("w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(csv_rows[0]) if csv_rows else [])
        writer.writeheader()
        writer.writerows(csv_rows)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-q", "--query", action="append", dest="queries", help="Kategori arama terimi (birden fazla verilebilir)")
    parser.add_argument("--pages", type=int, default=1, help="Kategori başına sayfa sayısı")
    parser.add_argument("--min-discount", type=float, default=10.0, help="Minimum indirim oranı (%%)")
    parser.add_argument("--top", type=int, default=20, help="Rapordaki satır sayısı")
    parser.add_argument("-o", "--out", default="reports", help="Çıktı klasörü")
    args = parser.parse_args()

    queries = args.queries or DEFAULT_QUERIES
    client = TrendyolClient()
    deals = scan(client, queries, pages=args.pages, min_discount=args.min_discount)
    outdir = Path(args.out) / datetime.now().strftime("%Y%m%d-%H%M")
    write_outputs(deals, queries, outdir, args.min_discount, args.top)
    verified = [d for d in deals if is_verified(d)]
    print(f"{len(deals)} indirimli ürün, {len(verified)} doğrulanmış. Rapor: {outdir / 'report.md'}")


if __name__ == "__main__":
    main()
