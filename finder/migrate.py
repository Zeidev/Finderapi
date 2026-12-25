"""Neon/Postgres şemasını uygular: ``python -m finder.migrate``.

``NEON_DATABASE_URL`` tanımlı değilse hiçbir şey yapmadan çıkar (CI'da güvenli).
Migration dosyaları ``migrations/`` klasöründe sıralı ``*.sql`` dosyalarıdır ve
idempotent yazılmalıdır (``IF NOT EXISTS`` vb.).
"""

from __future__ import annotations

import os
from pathlib import Path

MIGRATIONS_DIR = Path(__file__).resolve().parent.parent / "migrations"


def migrate(url: str) -> int:
    """Klasördeki tüm SQL dosyalarını sırayla uygular."""
    import psycopg

    files = sorted(MIGRATIONS_DIR.glob("*.sql"))
    if not files:
        print("[migrate] migrations/ altında SQL bulunamadı")
        return 0
    with psycopg.connect(url, autocommit=True) as conn:
        for path in files:
            conn.execute(path.read_text(encoding="utf-8"))
            print(f"[migrate] {path.name} uygulandı")
    return len(files)


def main() -> None:
    url = os.getenv("NEON_DATABASE_URL")
    if not url:
        print("[migrate] NEON_DATABASE_URL yok; migration atlandı")
        return
    migrate(url)


if __name__ == "__main__":
    main()
