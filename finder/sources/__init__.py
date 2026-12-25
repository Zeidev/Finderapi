"""Kaynak kayıt defteri.

Yeni bir pazaryeri eklemek için:
1. ``finder/sources/<site>.py`` dosyasında ``Source`` sınıfından türeyen bir adaptör yaz
   (``search`` ve ``describe`` metodları).
2. ``SOURCES`` sözlüğüne ekle.
"""

from finder.sources.base import Source
from finder.sources.hepsiburada import HepsiburadaSource
from finder.sources.trendyol import TrendyolSource
from finder.sources.trendyolmilla import TrendyolmillaSource

SOURCES: dict[str, type[Source]] = {
    TrendyolSource.key: TrendyolSource,
    HepsiburadaSource.key: HepsiburadaSource,
    TrendyolmillaSource.key: TrendyolmillaSource,
}
