"""Kaynak klasörlerindeki ``api_client.py`` modüllerini yükler.

Her kaynağın istemcisi kendi klasöründe durur (trendyol-api, hepsiburada-api).
Klasör adları tire içerdiği için normal import çalışmaz; modülleri yol üzerinden
tekil bir isimle yükleriz.
"""

from __future__ import annotations

import importlib.util
import sys
from functools import lru_cache
from pathlib import Path
from types import ModuleType

ROOT = Path(__file__).resolve().parent.parent


@lru_cache(maxsize=None)
def load_client(folder: str, module_name: str = "api_client") -> ModuleType:
    """``<ROOT>/<folder>/<module_name>.py`` dosyasını yükler."""
    path = ROOT / folder / f"{module_name}.py"
    if not path.is_file():
        raise ImportError(f"Kaynak istemcisi bulunamadı: {path}")
    name = f"finder_client_{folder.replace('-', '_')}_{module_name}"
    cached = sys.modules.get(name)
    if cached is not None:
        return cached
    spec = importlib.util.spec_from_file_location(name, path)
    if spec is None or spec.loader is None:
        raise ImportError(f"Modül yüklenemedi: {path}")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module
