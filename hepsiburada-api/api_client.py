"""Typed Python client for the Hepsiburada search, listing and product-detail APIs.

Endpoints were captured from live browser traffic on https://www.hepsiburada.com:
  * GET https://blackgate.hepsiburada.com/moriaapi/api/product
        ?page=<page>&pageType=Search&q=<query>&size=<size>
  * GET https://www.hepsiburada.com/api/v1/productDetail/sku/<sku>?merchant=<merchant>
  * GET https://www.hepsiburada.com/api/v1/product/listings/<sku>
  * GET https://hermesapi.hepsiburada.com/ProductDescription?Sku=<sku>
        (with SSR fallback to window.SF.PRODUCTDESCRIPTION on the product page)

Credentials, cookies and anonymous tokens are read from the ``.env`` file next to
this module (all keys prefixed with ``HEPSIBURADA_``). None are hardcoded here.
Akamai TLS/bot protection is bypassed with ``httpcloak`` when installed; plain
``requests.Session`` is used as the transport fallback and for cookie state.
On 401/403 the client automatically re-authenticates (fresh browser session and
anonymous cookies from the homepage) and retries once.
"""

from __future__ import annotations

import html as html_lib
import json
import math
import re
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Optional

import requests

# Load credentials/cookies/tokens from .env beside this file (a few lines, no deps).
_ENV_FILE = Path(__file__).with_name(".env")
for _line in _ENV_FILE.read_text(encoding="utf-8").splitlines() if _ENV_FILE.exists() else []:
    if _line.strip() and not _line.lstrip().startswith("#") and "=" in _line:
        _key, _val = _line.split("=", 1)
        import os as _os

        _os.environ.setdefault(_key.strip(), _val.strip())

import os

BASE_HOST = "https://www.hepsiburada.com"
LISTING_HOST = "https://blackgate.hepsiburada.com"
DESCRIPTION_HOST = "https://hermesapi.hepsiburada.com"
DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
_PRESETS = ("chrome-143", "chrome-141", "chrome-latest")
_IMAGE_SIZE = "1500"


class HepsiburadaError(Exception):
    """Base exception for Hepsiburada API failures."""


class HepsiburadaAuthError(HepsiburadaError):
    """Raised when bot protection / authentication still blocks a request."""


class HepsiburadaNotFoundError(HepsiburadaError):
    """Raised when the requested product does not exist."""


@dataclass(frozen=True)
class SearchResultItem:
    """One product card returned by the search/listing endpoint."""

    sku: str
    name: str
    link: str
    price: Optional[float]
    original_price: Optional[float]
    discount_rate: float
    images: tuple[str, ...]
    brand: Optional[str] = None
    product_id: Optional[str] = None
    merchant: Optional[str] = None
    rating: Optional[float] = None
    rating_count: int = 0
    category: Optional[str] = None


@dataclass(frozen=True)
class SearchPage:
    """A single page of search/listing results."""

    query: str
    page: int
    page_size: int
    total_count: int
    last_page: int
    items: tuple[SearchResultItem, ...]


@dataclass(frozen=True)
class ProductDetail:
    """Normalised product detail with price, discount, images, description and link."""

    sku: str
    name: str
    link: str
    price: Optional[float]
    original_price: Optional[float]
    discount_rate: float
    images: tuple[str, ...]
    description: str
    product_id: Optional[str] = None
    brand: Optional[str] = None
    merchant: Optional[str] = None
    description_html: Optional[str] = None


@dataclass
class _HttpResponse:
    """Small uniform wrapper around requests.Response and httpcloak.Response."""

    status_code: int
    headers: dict[str, str]
    content: bytes

    @property
    def text(self) -> str:
        return self.content.decode("utf-8", errors="replace")

    def json(self) -> Any:
        return json.loads(self.text)


def _num(value: Any) -> Optional[float]:
    """Convert an API numeric value to float, or None when absent/invalid."""
    if value is None or value == "":
        return None
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def _discount_rate(
    price: Optional[float], original_price: Optional[float], api_rate: Any = None
) -> float:
    """Compute a sane discount percentage from price, old price and the API rate."""
    if price is None or original_price is None or original_price <= price:
        return 0.0
    computed = round((original_price - price) / original_price * 100, 2)
    rate = _num(api_rate)
    return rate if rate is not None and rate > 0 else computed


def _image_url(template: Optional[str], size: str = _IMAGE_SIZE) -> Optional[str]:
    """Expand Hepsiburada's ``{size}`` image URL template."""
    if not template:
        return None
    return template.replace("{size}", size)


def _plain_text(raw_html: Optional[str]) -> str:
    """Strip HTML markup from a product description while keeping readable text."""
    if not raw_html:
        return ""
    text = re.sub(r"(?is)<(script|style)[^>]*>.*?</\1>", " ", raw_html)
    text = re.sub(r"(?i)<br\s*/?>|</(p|div|h[1-6]|li|tr)>", "\n", text)
    text = re.sub(r"<[^>]+>", " ", text)
    text = html_lib.unescape(text).replace("\xa0", " ")
    lines = [re.sub(r"[ \t]+", " ", line).strip() for line in text.splitlines()]
    return "\n".join(line for line in lines if line).strip()


def _extract_ssr_description(page_html: str, sku: str) -> Optional[str]:
    """Extract the description embedded in the product page SSR state."""
    marker = re.search(r"window\.SF\.PRODUCTDESCRIPTION.*?'STATE':\s*", page_html, re.S)
    if not marker:
        return None
    decoder = json.JSONDecoder()
    try:
        raw_state, _ = decoder.raw_decode('"' + page_html[marker.end():])
        state, _ = decoder.raw_decode(raw_state.strip())
        data = state.get("data", {}).get("data", {})
        if data.get("sku") == sku and data.get("description"):
            return str(data["description"])
        # Fall through to the first embedded description if SKU differs slightly.
        for block in re.findall(r"'STATE':\s*(\"(?:[^\"\\]|\\.)*\")", page_html):
            candidate, _ = decoder.raw_decode(json.loads(block).strip())
            desc = candidate.get("data", {}).get("data", {}).get("description")
            if desc:
                return str(desc)
    except (ValueError, KeyError, AttributeError):
        return None
    return None


class HepsiburadaClient:
    """Typed client for Hepsiburada search/listing and product-detail endpoints."""

    def __init__(
        self,
        *,
        cookie: Optional[str] = None,
        x_anon_id: Optional[str] = None,
        x_leo_anon_id: Optional[str] = None,
        user_agent: Optional[str] = None,
        preset: Optional[str] = None,
        proxy: Optional[str] = None,
        timeout: Optional[float] = None,
    ) -> None:
        self.cookie = cookie if cookie is not None else os.getenv("HEPSIBURADA_COOKIE", "")
        self.x_anon_id = x_anon_id or os.getenv("HEPSIBURADA_X_ANON_ID") or str(uuid.uuid4())
        self.x_leo_anon_id = (
            x_leo_anon_id or os.getenv("HEPSIBURADA_X_LEO_ANON_ID") or str(uuid.uuid4())
        )
        self.user_agent = user_agent or os.getenv("HEPSIBURADA_USER_AGENT") or DEFAULT_USER_AGENT
        self.preset = preset or os.getenv("HEPSIBURADA_PRESET") or _PRESETS[0]
        self.proxy = proxy if proxy is not None else os.getenv("HEPSIBURADA_PROXY", "")
        try:
            self.timeout = float(timeout if timeout is not None else os.getenv("HEPSIBURADA_TIMEOUT", 30))
        except ValueError:
            self.timeout = 30.0
        self._refresh_count = 0
        self._cloak: Any = None
        self.session = requests.Session()
        self._sync_requests_session()

    # ------------------------------------------------------------------ transport

    def _base_headers(self, referer: str = BASE_HOST + "/", origin: Optional[str] = None) -> dict[str, str]:
        headers = {
            "User-Agent": self.user_agent,
            "Accept": "application/json, text/plain, */*",
            "Accept-Language": "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7",
            "Referer": referer,
        }
        if self.cookie:
            headers["Cookie"] = self.cookie
        if origin:
            headers["Origin"] = origin
        return headers

    def _sync_requests_session(self) -> None:
        """Mirror current cookies and headers into the requests.Session."""
        self.session.headers.update(
            {
                "User-Agent": self.user_agent,
                "Accept": "application/json, text/plain, */*",
                "Accept-Language": "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7",
                "x-client-id": "MoriaDesktop",
                "x-anon-id": self.x_anon_id,
                "x-leo-anon-id": self.x_leo_anon_id,
            }
        )
        if self.cookie:
            self.session.headers["Cookie"] = self.cookie
        else:
            self.session.headers.pop("Cookie", None)

    def _get_cloak(self) -> Any:
        if self._cloak is None:
            try:
                import httpcloak
            except ImportError:
                return None
            kwargs: dict[str, Any] = {"preset": self.preset}
            if self.proxy:
                kwargs["proxy"] = self.proxy
            self._cloak = httpcloak.Session(**kwargs)
        return self._cloak

    def _sync_cookies_from_cloak(self) -> None:
        cloak = getattr(self, "_cloak", None)
        if cloak is None:
            return
        parts: list[str] = []
        for cookie in cloak.cookies:
            if ".hepsiburada.com" not in (getattr(cookie, "domain", "") or ""):
                continue
            name, value = getattr(cookie, "name", ""), getattr(cookie, "value", "")
            if name and value:
                self.session.cookies.set(name, value, domain=".hepsiburada.com", path="/")
                parts.append(f"{name}={value}")
        if parts:
            self.cookie = "; ".join(parts)
            self.session.headers.pop("Cookie", None)

    def _refresh_session(self) -> None:
        """Re-auth/refresh: recreate the browser TLS session and load fresh cookies."""
        self._refresh_count += 1
        self.x_anon_id = str(uuid.uuid4())
        self.x_leo_anon_id = str(uuid.uuid4())
        cloak = self._get_cloak()
        if cloak is not None:
            try:
                cloak.close()
            except Exception:
                pass
            self._cloak = None
            self.preset = _PRESETS[min(self._refresh_count, len(_PRESETS) - 1)]
            cloak = self._get_cloak()
            if cloak is not None:
                resp = cloak.get(BASE_HOST + "/", timeout=max(10, int(math.ceil(self.timeout))))
                if resp.status_code == 200:
                    self._sync_cookies_from_cloak()
                    self._sync_requests_session()
                    return
        self.session.cookies.clear()
        self._sync_requests_session()

    def _send(
        self,
        method: str,
        url: str,
        *,
        params: Optional[dict[str, Any]] = None,
        headers: Optional[dict[str, str]] = None,
        timeout: Optional[float] = None,
        _attempt: int = 0,
    ) -> _HttpResponse:
        merged = self._base_headers(referer=(headers or {}).get("Referer", BASE_HOST + "/"))
        merged.update(headers or {})
        if self.cookie and "Cookie" not in (headers or {}):
            merged["Cookie"] = self.cookie
        eff_timeout = timeout if timeout is not None else self.timeout

        cloak = self._get_cloak()
        if cloak is not None:
            raw = cloak.request(
                method,
                url,
                params=params,
                headers=merged,
                timeout=max(1, int(math.ceil(eff_timeout))),
            )
            resp = _HttpResponse(raw.status_code, dict(raw.headers), raw.content)
            self._sync_cookies_from_cloak()
        else:
            raw = self.session.request(method, url, params=params, headers=merged, timeout=eff_timeout)
            resp = _HttpResponse(raw.status_code, dict(raw.headers), raw.content)

        if resp.status_code in (401, 403) and _attempt == 0:
            self._refresh_session()
            return self._send(
                method, url, params=params, headers=headers, timeout=timeout, _attempt=1
            )
        return resp

    def _get_json(
        self, url: str, *, params: Optional[dict[str, Any]] = None, headers: Optional[dict[str, str]] = None
    ) -> Any:
        resp = self._send("GET", url, params=params, headers=headers)
        if resp.status_code == 404:
            raise HepsiburadaNotFoundError(f"Bulunamadı: {url}")
        if resp.status_code in (401, 403):
            raise HepsiburadaAuthError(
                f"Hepsiburada bot koruması engelledi (HTTP {resp.status_code}). "
                "httpcloak kurulu olduğundan emin olun veya .env içindeki COOKIE değerini yenileyin."
            )
        if not 200 <= resp.status_code < 300:
            raise HepsiburadaError(f"HTTP {resp.status_code} for {url}: {resp.text[:200]}")
        try:
            return resp.json()
        except ValueError as exc:
            raise HepsiburadaError(f"Geçersiz JSON yanıtı ({url}): {resp.text[:200]}") from exc

    # --------------------------------------------------------------- API endpoints

    def search_products(self, query: str, page: int = 1, size: int = 36) -> SearchPage:
        """Search/list products via ``/moriaapi/api/product``.

        Args:
            query: Search term (e.g. ``"iphone"``).
            page: 1-based result page.
            size: Products per page (site default is 36).

        Returns:
            SearchPage with normalised price, old price, discount rate, images and link.
        """
        url = f"{LISTING_HOST}/moriaapi/api/product"
        params = {"page": page, "pageType": "Search", "q": query, "size": size}
        headers = {
            "x-client-id": "MoriaDesktop",
            "x-anon-id": self.x_anon_id,
            "x-leo-anon-id": self.x_leo_anon_id,
            "Origin": BASE_HOST,
            "Referer": f"{BASE_HOST}/ara?q={query}",
        }
        data = self._get_json(url, params=params, headers=headers)
        items: list[SearchResultItem] = []
        for product in data.get("products") or []:
            variants = product.get("variantList") or []
            variant = next((v for v in variants if v.get("isDefault")), None) or (
                variants[0] if variants else {}
            )
            price_info = (variant.get("listing") or {}).get("priceInfo") or {}
            price = _num(price_info.get("price"))
            original_price = _num(price_info.get("originalPrice"))
            rate = _discount_rate(price, original_price, price_info.get("discountRate"))
            raw_path = variant.get("url") or ""
            link = raw_path if raw_path.startswith("http") else BASE_HOST + raw_path
            images = tuple(
                url_
                for img in (variant.get("images") or [])
                if (url_ := _image_url(img.get("link")))
            )
            items.append(
                SearchResultItem(
                    sku=str(variant.get("sku") or product.get("productId") or ""),
                    name=str(variant.get("name") or product.get("brand") or ""),
                    link=link,
                    price=price,
                    original_price=original_price,
                    discount_rate=rate,
                    images=images,
                    brand=product.get("brand"),
                    product_id=product.get("productId"),
                    merchant=(variant.get("listing") or {}).get("merchantName"),
                    rating=_num(product.get("customerReviewRating")),
                    rating_count=int(_num(product.get("customerReviewCount")) or 0),
                    category=(product.get("mainCategory") or {}).get("name"),
                )
            )
        return SearchPage(
            query=query,
            page=int(_num(data.get("currentPage")) or page),
            page_size=int(_num(data.get("pageSize")) or size),
            total_count=int(_num(data.get("totalProductCount")) or len(items)),
            last_page=int(_num(data.get("lastPage")) or 1),
            items=tuple(items),
        )

    def get_product_detail(self, sku: str, merchant: str = "Hepsiburada") -> ProductDetail:
        """Fetch product details via ``/api/v1/productDetail/sku/<sku>``.

        Includes fiyat, eski fiyat, indirim oranı, görseller, açıklama ve link.
        """
        url = f"{BASE_HOST}/api/v1/productDetail/sku/{sku}"
        payload = self._get_json(url, params={"merchant": merchant}, headers={"Referer": BASE_HOST + "/"})
        product = (payload.get("data") or {}).get("product") or {}
        if not product:
            raise HepsiburadaNotFoundError(f"Ürün detayı boş: {sku}")

        prices = product.get("prices") or []
        current = prices[-1] if prices else {}
        price = _num(current.get("value"))
        original_price = None
        if len(prices) > 1:
            for entry in prices[:-1]:
                candidate = _num(entry.get("value"))
                if candidate is not None and (original_price is None or candidate > original_price):
                    original_price = candidate
        if original_price is None:
            for listing in product.get("listings") or []:
                if (listing.get("buyboxOrder") or 99) == 1:
                    original_price = _num(listing.get("originalPrice"))
                    break
        rate = _discount_rate(price, original_price, current.get("discountRate"))

        images = tuple(
            url_
            for media in sorted(product.get("media") or [], key=lambda m: m.get("showOrder") or 0)
            if (url_ := _image_url(media.get("url")))
        )
        if not images:
            images = tuple(
                url_
                for v in product.get("variants") or []
                if (url_ := _image_url(v.get("thumbnailNotFormatted") or v.get("thumbnail")))
            )

        seo = (payload.get("data") or {}).get("seoInformation") or {}
        structured = seo.get("productStructuredData") or {}
        variants = product.get("variants") or []
        default_variant = next((v for v in variants if v.get("isDefault")), None)
        link = (
            (default_variant or {}).get("url")
            or structured.get("url")
            or f"{BASE_HOST}/{product.get('slugName') or 'urun'}-p-{sku}"
        )
        if isinstance(link, list):
            link = link[0] if link else f"{BASE_HOST}/{product.get('slugName') or 'urun'}-p-{sku}"
        if not str(link).startswith("http"):
            link = BASE_HOST + str(link)

        desc_html, desc_text = self.get_product_description(sku, link=link)
        return ProductDetail(
            sku=str(product.get("sku") or sku),
            name=str(seo.get("h1") or product.get("name") or ""),
            link=str(link),
            price=price,
            original_price=original_price,
            discount_rate=rate,
            images=images,
            description=desc_text,
            product_id=product.get("productId"),
            brand=product.get("brand"),
            merchant=(product.get("merchant") or {}).get("name"),
            description_html=desc_html,
        )

    def get_product_listings(self, sku: str) -> list[dict[str, Any]]:
        """Fetch all seller listings for a SKU via ``/api/v1/product/listings/<sku>``."""
        url = f"{BASE_HOST}/api/v1/product/listings/{sku}"
        payload = self._get_json(url, headers={"Referer": BASE_HOST + "/"})
        return list((payload.get("data") or {}).get("listings") or [])

    def get_product_description(
        self, sku: str, link: Optional[str] = None
    ) -> tuple[Optional[str], str]:
        """Fetch the product description (HTML + plain text).

        Tries the ``hermesapi`` ProductDescription endpoint first, then falls back
        to the ``window.SF.PRODUCTDESCRIPTION`` SSR state on the product HTML page.
        """
        hermes_url = f"{DESCRIPTION_HOST}/ProductDescription"
        try:
            resp = self._send(
                "GET",
                hermes_url,
                params={"Sku": sku},
                headers={"Referer": link or BASE_HOST + "/"},
                timeout=6.0,
            )
            if resp.status_code == 200:
                data = resp.json()
                raw_html = (data.get("data") or {}).get("description") or data.get("description")
                if raw_html:
                    return str(raw_html), _plain_text(str(raw_html))
        except Exception:
            # Best-effort endpoint: hermesapi may be unreachable; SSR fallback below.
            pass

        page_url = link or f"{BASE_HOST}/urun-p-{sku}"
        resp = self._send("GET", page_url, headers={"Accept": "text/html"})
        if resp.status_code == 404:
            raise HepsiburadaNotFoundError(f"Ürün sayfası bulunamadı: {page_url}")
        if resp.status_code in (401, 403):
            raise HepsiburadaAuthError(f"Ürün açıklaması engellendi (HTTP {resp.status_code})")
        raw_html = _extract_ssr_description(resp.text, sku)
        return raw_html, _plain_text(raw_html)

    def close(self) -> None:
        """Release underlying sessions."""
        self.session.close()
        if self._cloak is not None:
            try:
                self._cloak.close()
            except Exception:
                pass

    def __enter__(self) -> "HepsiburadaClient":
        return self

    def __exit__(self, *_exc: object) -> None:
        self.close()


def main() -> None:
    """Example usage: search, then print all requested fields for the first product."""
    import sys

    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    with HepsiburadaClient() as client:
        page = client.search_products("iphone", page=1, size=36)
        print(f"Arama: {page.query} | toplam {page.total_count} ürün, {len(page.items)} sonuç")
        for item in page.items[:3]:
            print(
                f"  - {item.name}\n"
                f"    fiyat={item.price} eski_fiyat={item.original_price} "
                f"indirim=%{item.discount_rate} görseller={len(item.images)} link={item.link}"
            )

        if not page.items:
            print("Sonuç bulunamadı.")
            return
        featured = next((item for item in page.items if item.discount_rate > 0), page.items[0])
        detail = client.get_product_detail(featured.sku)
        print("\nÜrün detayı:")
        print(f"  ad       : {detail.name}")
        print(f"  fiyat    : {detail.price}")
        print(f"  eski fiyat: {detail.original_price}")
        print(f"  indirim  : %{detail.discount_rate}")
        print(f"  görseller: {len(detail.images)}")
        for image in detail.images[:3]:
            print(f"    {image}")
        print(f"  açıklama : {detail.description[:300]}")
        print(f"  link     : {detail.link}")


if __name__ == "__main__":
    main()
