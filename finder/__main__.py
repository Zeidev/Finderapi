"""Komut satırı girişi: ``python -m finder``.

Örnekler:
    python -m finder                                # tüm kaynaklar, 14 kategori
    python -m finder -s trendyol -q laptop          # sadece Trendyol, tek kategori
    python -m finder -s trendyol -s hepsiburada --pages 2 --out feed
"""

from __future__ import annotations

import argparse
from pathlib import Path

from finder.scanner import scan_all
from finder.sources import SOURCES


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m finder", description=__doc__)
    parser.add_argument("-s", "--source", action="append", dest="sources", help="Kaynak anahtarı (trendyol, hepsiburada); varsayılan: hepsi")
    parser.add_argument("-q", "--query", action="append", dest="queries", help="Kategori/arama terimi; varsayılan: yerleşik liste")
    parser.add_argument("--pages", type=int, default=1)
    parser.add_argument("--delay", type=float, default=1.5)
    parser.add_argument("--min-discount", type=float, default=None, help="Tüm kaynaklar için indirim eşiği; varsayılan: kaynağın kendi eşiği")
    parser.add_argument("--max-descriptions", type=int, default=40)
    parser.add_argument("--out", default="feed")
    args = parser.parse_args()

    source_keys = args.sources or list(SOURCES)
    unknown = [key for key in source_keys if key not in SOURCES]
    if unknown:
        parser.error(f"Bilinmeyen kaynak: {', '.join(unknown)} (seçenekler: {', '.join(SOURCES)})")

    feed = scan_all(
        source_keys=source_keys,
        queries=args.queries or None,
        pages=args.pages,
        delay=args.delay,
        min_discount=args.min_discount,
        max_descriptions=args.max_descriptions,
        outdir=Path(args.out),
    )
    print(f"{feed['stats']['deal_count']} firsat ({feed['stats']['verified_count']} dogrulanmis) -> {Path(args.out) / 'latest.json'}")
    for key, counts in feed["stats"]["by_source"].items():
        print(f"  {key}: {counts['deal_count']} firsat, {counts['verified_count']} dogrulanmis")


if __name__ == "__main__":
    main()
