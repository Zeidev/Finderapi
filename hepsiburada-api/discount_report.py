"""Hepsiburada'da indirimli ürünleri tarar ve rapor üretir.

Trendyol'daki "Son N Günün En Düşük Fiyatı" gibi doğrulama etiketleri Hepsiburada
arama API'sinde yok; bu yüzden rapor indirimi API'nin kendi `discountRate` /
`originalPrice` alanlarıyla hesaplar ve kaliteyi puan/yorum sayısıyla işaretler.

Kullanım:
    python discount_report.py                     # varsayılan kategoriler
    python discount_report.py -q laptop -q "cep telefonu" --pages 2
"""

from __future__ import annotations

import argparse
import csv
import json
import time
from dataclasses import asdict, dataclass
from datetime import datetime
from pathlib import Path

from api_client import HepsiburadaClient, SearchResultItem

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
class HbDeal:
    sku: str
    name: str
    brand: str
    url: str
    price: float
    old_price: float
    discount_pct: float
    rating: float | None
    rating_count: int
    merchant: str | None
    images: list[str]
    query: str


def parse_deal(item: SearchResultItem, query: str = "") -> HbDeal | None:
    if item.price is None or not item.original_price or item.original_price <= item.price:
        return None
    discount = round((item.original_price - item.price) / item.original_price * 100, 1)
    return HbDeal(
        sku=item.sku,
        name=item.name,
        brand=str(item.brand or ""),
        url=item.link,
        price=item.price,
        old_price=item.original_price,
        discount_pct=discount,
        rating=item.rating,
        rating_count=item.rating_count,
        merchant=item.merchant,
        images=list(item.images),
        query=query,
    )


def scan(
    client: HepsiburadaClient,
    queries: list[str],
    pages: int = 1,
    delay: float = 1.2,
    min_discount: float = 1.0,
) -> list[HbDeal]:
    seen: dict[str, HbDeal] = {}
    for query in queries:
        for page in range(1, pages + 1):
            try:
                result = client.search_products(query, page=page)
            except Exception as exc:  # ağ hatası tüm taramayı bozmasın
                print(f"[uyarı] {query} s.{page}: {exc}")
                break
            for item in result.items:
                deal = parse_deal(item, query)
                if deal is None or deal.discount_pct < min_discount:
                    continue
                current = seen.get(deal.sku)
                if current is None or deal.price < current.price:
                    seen[deal.sku] = deal
            if delay:
                time.sleep(delay)
    return list(seen.values())


def _fmt_tl(value: float | None) -> str:
    if value is None:
        return "-"
    return f"{value:,.2f}".replace(",", "X").replace(".", ",").replace("X", ".")


def build_markdown(deals: list[HbDeal], queries: list[str], min_discount: float, top: int = 20) -> str:
    ordered = sorted(deals, key=lambda d: d.discount_pct, reverse=True)
    lines = [
        "# Hepsiburada İndirim Raporu",
        "",
        f"Tarih: {datetime.now().strftime('%Y-%m-%d %H:%M')}",
        f"Taranan kategori: {len(queries)} ({', '.join(queries)})",
        f"İndirimli ürün: {len(ordered)} | eşik: >= %{min_discount}",
        "",
        "Not: Hepsiburada arama API'si Trendyol'daki gibi 'Son N Günün En Düşük Fiyatı' gibi "
        "doğrulama etiketleri döndürmüyor; indirim, `originalPrice` ile `price` farkından hesaplanıyor.",
        "",
        f"## En yüksek indirimler (ilk {top})",
        "",
        "| Ürün | Marka | Fiyat | Eski fiyat | İndirim | Puan |",
        "| --- | --- | ---: | ---: | ---: | --- |",
    ]
    for d in ordered[:top]:
        rating = f"{d.rating:.1f} ({d.rating_count})" if d.rating is not None else "-"
        lines.append(
            f"| [{d.name[:60]}]({d.url}) | {d.brand} | {_fmt_tl(d.price)} TL | {_fmt_tl(d.old_price)} TL | "
            f"%{d.discount_pct} | {rating} |"
        )
    return "\n".join(lines) + "\n"


def write_outputs(deals: list[HbDeal], queries: list[str], outdir: Path, min_discount: float, top: int) -> None:
    outdir.mkdir(parents=True, exist_ok=True)
    (outdir / "report.md").write_text(build_markdown(deals, queries, min_discount, top), encoding="utf-8")
    rows = [asdict(d) for d in sorted(deals, key=lambda d: d.discount_pct, reverse=True)]
    (outdir / "deals.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")
    csv_rows = [{**row, "images": " | ".join(row["images"])} for row in rows]
    with (outdir / "deals.csv").open("w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(csv_rows[0]) if csv_rows else [])
        writer.writeheader()
        writer.writerows(csv_rows)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-q", "--query", action="append", dest="queries")
    parser.add_argument("--pages", type=int, default=1)
    parser.add_argument("--min-discount", type=float, default=1.0)
    parser.add_argument("--top", type=int, default=20)
    parser.add_argument("-o", "--out", default="reports")
    args = parser.parse_args()

    queries = args.queries or DEFAULT_QUERIES
    client = HepsiburadaClient()
    deals = scan(client, queries, pages=args.pages, min_discount=args.min_discount)
    outdir = Path(args.out) / datetime.now().strftime("%Y%m%d-%H%M")
    write_outputs(deals, queries, outdir, args.min_discount, args.top)
    print(f"{len(deals)} indirimli ürün. Rapor: {outdir / 'report.md'}")


if __name__ == "__main__":
    main()
