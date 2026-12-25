"""Kaynak (pazaryeri) adaptörü arayüzü."""

from __future__ import annotations

from abc import ABC, abstractmethod

from finder.models import Deal


class Source(ABC):
    """Bir pazaryerinden indirimli ürünleri çeken adaptör.

    Yeni bir site eklemek için bu sınıfı miras alan bir modül yazın, sonra
    ``finder/sources/__init__.py`` içindeki ``SOURCES`` sözlüğüne ekleyin.
    """

    key: str
    label: str
    min_discount: float = 10.0
    default_queries: list[str] | None = None

    @abstractmethod
    def search(self, queries: list[str], pages: int, delay: float, min_discount: float) -> list[Deal]:
        """Kategorilerde arar; eşiği geçen ürünleri normalize edilmiş olarak döndürür."""

    @abstractmethod
    def describe(self, deal: Deal) -> tuple[str, str | None]:
        """Ürün açıklamasını (düz metin, iframe URL'si) döndürür; yoksa ("", None)."""
