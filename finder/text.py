"""Açıklama HTML'ini metne çeviren yardımcılar."""

from __future__ import annotations

import html
import re


def html_to_text(markup: str) -> str:
    text = re.sub(r"<[^>]+>", " ", markup or "")
    return re.sub(r"\s+", " ", html.unescape(text)).strip()


def extract_description(markup: str) -> tuple[str, str | None]:
    """HTML içindeki düz metni ve varsa iframe kaynağını döndürür."""
    match = re.search(r'<iframe[^>]+src="([^"]+)"', markup or "")
    return html_to_text(markup), (html.unescape(match.group(1)) if match else None)
