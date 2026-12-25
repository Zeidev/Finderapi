"""Trendyolmilla (trendyol-milla.com) kaynağı.

Trendyolmilla, Trendyol'un moda markası; API'si Trendyol ile aynı yapıda ama
ayrı gateway (``apigw.trendyol-milla.com``) ve ``channelId=8`` kullanıyor.
"""

from __future__ import annotations

from finder.sources.trendyol import TrendyolSource


class TrendyolmillaSource(TrendyolSource):
    key = "trendyolmilla"
    label = "Trendyolmilla"
    min_discount = 10.0
    default_queries = [
        "elbise",
        "gömlek",
        "tişört",
        "pantolon",
        "kazak",
        "hırka",
        "mont",
        "kaban",
        "etek",
        "ayakkabı",
        "çanta",
        "aksesuar",
    ]

    def __init__(self) -> None:
        super().__init__()
        client = self.client
        client.base_url = "https://apigw.trendyol-milla.com"
        client.web_url = "https://www.trendyol-milla.com"
        client.origin = client.web_url
        client.referer = client.web_url + "/"
        client.web_req_host = "www.trendyol-milla.com"
        client.channel_id = "8"
        client.cookie_header = ""
