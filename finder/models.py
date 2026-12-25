"""Tüm kaynakların ortak ürün/fırsat modeli."""

from __future__ import annotations

from dataclasses import dataclass, field


@dataclass
class Deal:
    """Bir pazaryerinden normalize edilmiş indirimli ürün."""

    source: str
    id: str
    name: str
    brand: str
    category: str
    url: str
    price: float
    old_price: float
    discount_pct: float
    images: list[str] = field(default_factory=list)
    description: str = ""
    description_iframe: str | None = None
    rating: float | None = None
    rating_count: int = 0
    merchant: str | None = None
    trust_signals: list[str] = field(default_factory=list)
    lowest_window: int | None = None
    sponsored: bool = False
    query: str = ""

    @property
    def key(self) -> str:
        """State ve feed içinde kullanılan tekil anahtar."""
        return f"{self.source}:{self.id}"

    @property
    def verified(self) -> bool:
        """Kaynağın kendi doğrulama sinyali var mı."""
        return self.lowest_window is not None or bool(self.trust_signals)
