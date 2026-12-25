"""Typed Python client for Trendyol's public storefront APIs.

Endpoints were captured from browser network traffic on https://www.trendyol.com
(search, category listing, product detail, reviews, suggestions and supporting
widgets). Credentials live exclusively in the sibling ``.env`` file.
"""

from __future__ import annotations

import json
import os
from pathlib import Path
from typing import Any, Mapping, Sequence
from urllib.parse import quote

import requests

_ENV_PATH = Path(__file__).resolve().parent / ".env"


def _load_dotenv(path: Path = _ENV_PATH) -> None:
    """Load KEY=VALUE lines from ``path`` into the process environment."""
    if not path.is_file():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        os.environ.setdefault(key.strip(), value.strip())


_load_dotenv()


def _parse_cookie_header(header: str) -> dict[str, str]:
    """Convert a browser ``Cookie`` header into a name/value mapping."""
    cookies: dict[str, str] = {}
    for part in header.split(";"):
        part = part.strip()
        if "=" in part:
            name, value = part.split("=", 1)
            cookies[name.strip()] = value.strip()
    return cookies


class TrendyolAPIError(RuntimeError):
    """Raised when a Trendyol API call returns an error status or invalid JSON."""

    def __init__(
        self,
        message: str,
        *,
        status_code: int | None = None,
        url: str | None = None,
        response: requests.Response | None = None,
    ) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.url = url
        self.response = response


class TrendyolClient:
    """``requests.Session``-backed client for captured ``apigw.trendyol.com`` APIs."""

    SEARCH_PREFIX = "/discovery-sfint-search-service"
    PRODUCT_PREFIX = "/discovery-storefront-trproductgw-service"
    BROWSING_PREFIX = "/discovery-sfint-browsing-service"
    ACCOUNT_PREFIX = "/discovery-sfint-account-service"
    CHECKOUT_PREFIX = "/discovery-sfint-checkout-service"
    SEO_PREFIX = "/discovery-storefrontmarketing-seo-gateway-service"

    def __init__(
        self,
        *,
        env_path: Path = _ENV_PATH,
        timeout: float = 20.0,
        session: requests.Session | None = None,
        auto_reauth: bool = True,
    ) -> None:
        if env_path != _ENV_PATH:
            _load_dotenv(env_path)
        self.base_url = os.getenv("TRENDYOL_BASE_URL", "https://apigw.trendyol.com").rstrip("/")
        self.web_url = os.getenv("TRENDYOL_WEB_URL", "https://www.trendyol.com").rstrip("/")
        self.user_agent = os.getenv("TRENDYOL_USER_AGENT", "Mozilla/5.0")
        self.origin = os.getenv("TRENDYOL_ORIGIN", self.web_url)
        self.web_req_host = os.getenv("TRENDYOL_WEB_REQ_HOST", self.web_url.split("://", 1)[-1].split("/", 1)[0])
        self.referer = os.getenv("TRENDYOL_REFERER", f"{self.web_url}/")
        self.accept_language = os.getenv("TRENDYOL_ACCEPT_LANGUAGE", "tr-TR,tr;q=0.9")
        self.storefront_id = os.getenv("TRENDYOL_STOREFRONT_ID", "1")
        self.country_code = os.getenv("TRENDYOL_COUNTRY_CODE", "TR")
        self.language = os.getenv("TRENDYOL_LANGUAGE", "tr")
        self.channel_id = os.getenv("TRENDYOL_CHANNEL_ID", "1")
        self.baggage = os.getenv("TRENDYOL_BAGGAGE", "")
        self.access_token = os.getenv("TRENDYOL_ACCESS_TOKEN", "")
        self.refresh_token = os.getenv("TRENDYOL_REFRESH_TOKEN", "")
        self.refresh_url = os.getenv("TRENDYOL_REFRESH_URL", "")
        self.cookie_header = os.getenv("TRENDYOL_COOKIE_HEADER", "")
        self.csrf_secret = os.getenv("TRENDYOL_CSRF_SECRET", "")
        self.anon_user_id = os.getenv("TRENDYOL_ANON_USER_ID", "")
        self.timeout = timeout
        self.auto_reauth = auto_reauth
        self.session = session or requests.Session()
        self._seed_cookies()

    # ------------------------------------------------------------------ core

    def _seed_cookies(self) -> None:
        """Apply captured cookies from ``.env`` to the session."""
        for name, value in _parse_cookie_header(self.cookie_header).items():
            self.session.cookies.set(name, value, domain=".trendyol.com", path="/")

    def _base_headers(self, web_req_source: str | None = None) -> dict[str, str]:
        headers: dict[str, str] = {
            "User-Agent": self.user_agent,
            "Accept": "*/*",
            "Accept-Language": self.accept_language,
            "Origin": self.origin,
            "Referer": self.referer,
            "x-web-req-host": self.web_req_host,
        }
        if self.access_token:
            headers["Authorization"] = f"Bearer {self.access_token}"
        if self.baggage:
            headers["baggage"] = self.baggage
        if web_req_source:
            headers["x-web-req-source"] = web_req_source
        if self.csrf_secret:
            headers["x-csrf-token"] = self.csrf_secret
        return headers

    def _locale_params(self) -> dict[str, str]:
        return {
            "storefrontId": self.storefront_id,
            "countryCode": self.country_code,
            "language": self.language,
            "channelId": self.channel_id,
        }

    @staticmethod
    def _is_auth_or_bot_block(response: requests.Response) -> bool:
        if response.status_code in (401, 403, 429):
            reason = response.headers.get("proxy-reason", "")
            body = response.text[:500].lower()
            return (
                response.status_code in (401, 403)
                or "blocked" in reason.lower()
                or "cloudflare" in body
                or "captcha" in body
            )
        return False

    def reauthenticate(self) -> bool:
        """Refresh session cookies/tokens when the API rejects the current session.

        If ``TRENDYOL_REFRESH_URL`` and ``TRENDYOL_REFRESH_TOKEN`` are configured,
        a token refresh is attempted first. Otherwise the storefront homepage is
        loaded to obtain new Cloudflare cookies, then the captured ``.env``
        cookies are re-applied so stable session cookies are not lost.
        """
        if self.refresh_url and self.refresh_token:
            try:
                resp = self.session.post(
                    self.refresh_url,
                    json={"refreshToken": self.refresh_token},
                    headers={"User-Agent": self.user_agent, "Origin": self.origin},
                    timeout=self.timeout,
                )
                resp.raise_for_status()
                data = resp.json()
                new_access = data.get("accessToken") or data.get("token")
                if new_access:
                    self.access_token = new_access
                new_refresh = data.get("refreshToken")
                if new_refresh:
                    self.refresh_token = new_refresh
                    os.environ["TRENDYOL_REFRESH_TOKEN"] = new_refresh
                return True
            except (requests.RequestException, ValueError, AttributeError):
                pass
        try:
            self.session.get(
                self.web_url,
                headers={"User-Agent": self.user_agent, "Accept-Language": self.accept_language},
                timeout=self.timeout,
            )
        except requests.RequestException:
            pass
        self._seed_cookies()
        return True

    def _request(
        self,
        method: str,
        path: str,
        *,
        params: Mapping[str, Any] | None = None,
        json_body: Any = None,
        headers: Mapping[str, str] | None = None,
        original_url: str | None = None,
        web_req_source: str | None = None,
        retry_on_auth: bool = True,
    ) -> Any:
        """Execute an API request, returning decoded JSON (or text) and handling re-auth."""
        url = f"{self.base_url}{path}"
        request_headers = self._base_headers(web_req_source)
        if original_url:
            request_headers["x-web-req-originalurl"] = original_url
        if json_body is not None:
            request_headers["Content-Type"] = "application/json"
        if headers:
            request_headers.update(headers)

        for attempt in range(2):
            try:
                response = self.session.request(
                    method.upper(),
                    url,
                    params=params,
                    json=json_body,
                    headers=request_headers,
                    timeout=self.timeout,
                )
            except requests.RequestException as exc:
                raise TrendyolAPIError(f"Request failed: {exc}", url=url) from exc

            if (
                attempt == 0
                and self.auto_reauth
                and retry_on_auth
                and self._is_auth_or_bot_block(response)
            ):
                self.reauthenticate()
                self._seed_cookies()
                continue

            if not response.ok:
                raise TrendyolAPIError(
                    f"HTTP {response.status_code} for {method.upper()} {url}: {response.text[:300]}",
                    status_code=response.status_code,
                    url=url,
                    response=response,
                )
            if not response.content:
                return None
            try:
                return response.json()
            except ValueError:
                return response.text
        raise TrendyolAPIError("Unreachable retry state", url=url)

    # -------------------------------------------------------- search & browse

    def search_products(
        self,
        query: str,
        *,
        page: int = 1,
        path_model: str = "sr",
        search_strategy: str = "DEFAULT",
        is_ty_plus_included: bool = False,
        offset_parameters: str | None = None,
        extra_params: Mapping[str, Any] | None = None,
    ) -> dict[str, Any]:
        """Search products by text (``/api/search/v2/products``)."""
        params: dict[str, Any] = {
            "q": query,
            "pathModel": path_model,
            "pi": page,
            "initialSearchText": query,
            "searchStrategy": search_strategy,
            "isTyPlusIncluded": str(is_ty_plus_included).lower(),
            **self._locale_params(),
        }
        if offset_parameters:
            params["offsetParameters"] = offset_parameters
        if extra_params:
            params.update(extra_params)
        result = self._request(
            "GET",
            f"{self.SEARCH_PREFIX}/api/search/v2/products",
            params=params,
            original_url=f"/sr?q={quote(query)}",
            web_req_source="single-search-result",
        )
        if not isinstance(result, dict):
            raise TrendyolAPIError("Unexpected search response type")
        return result

    def list_category_products(
        self,
        path_model: str,
        *,
        page: int = 1,
        search_strategy: str = "DEFAULT",
        is_ty_plus_included: bool = False,
        extra_params: Mapping[str, Any] | None = None,
    ) -> dict[str, Any]:
        """List products for a category slug, e.g. ``laptop-x-c103108``."""
        params: dict[str, Any] = {
            "pathModel": path_model,
            "pi": page,
            "searchStrategy": search_strategy,
            "isTyPlusIncluded": str(is_ty_plus_included).lower(),
            **self._locale_params(),
        }
        if extra_params:
            params.update(extra_params)
        result = self._request(
            "GET",
            f"{self.SEARCH_PREFIX}/api/search/v2/products",
            params=params,
            original_url=f"/{path_model}",
            web_req_source="single-search-result",
        )
        if not isinstance(result, dict):
            raise TrendyolAPIError("Unexpected category response type")
        return result

    def get_search_aggregations(
        self,
        *,
        query: str | None = None,
        path_model: str | None = None,
    ) -> dict[str, Any]:
        """Fetch filter aggregations for a search query or a category slug."""
        params = self._locale_params()
        if query is not None:
            params["q"] = query
            params["pathModel"] = path_model or "sr"
            original_url = f"/sr?q={quote(query)}"
        elif path_model is not None:
            params["pathModel"] = path_model
            original_url = f"/{path_model}"
        else:
            raise ValueError("Provide query and/or path_model")
        result = self._request(
            "GET",
            f"{self.SEARCH_PREFIX}/api/search/v1/aggregations",
            params=params,
            original_url=original_url,
            web_req_source="single-search-result",
        )
        if not isinstance(result, dict):
            raise TrendyolAPIError("Unexpected aggregation response type")
        return result

    def get_color_variants(self, product_group_ids: Sequence[int | str]) -> Any:
        """Get color variant info for product group IDs."""
        params = {
            **self._locale_params(),
            "productGroupIds": ",".join(str(item) for item in product_group_ids),
        }
        return self._request(
            "GET",
            f"{self.SEARCH_PREFIX}/api/search/v1/color-variants",
            params=params,
            web_req_source="single-search-result",
        )

    def post_social_proof(self, contents: Sequence[Mapping[str, Any]]) -> Any:
        """Fetch social proof counters for ``[{"contentId": ..., "listingIds": [...]}]``."""
        return self._request(
            "POST",
            f"{self.SEARCH_PREFIX}/api/social-proof/v1",
            params=self._locale_params(),
            json_body={"contents": list(contents)},
            original_url="/sr",
            web_req_source="single-search-result",
        )

    def post_delivery_date_bulk(self, contents: Sequence[Mapping[str, Any]]) -> Any:
        """Fetch delivery-date estimates in bulk for listing IDs."""
        return self._request(
            "POST",
            f"{self.SEARCH_PREFIX}/api/delivery-date-bulk/v1/contents",
            params={"channelId": self.channel_id},
            json_body={"contents": list(contents)},
        )

    def get_popular_suggestions(self) -> Any:
        """Fetch popular search suggestions."""
        return self._request(
            "GET",
            f"{self.SEARCH_PREFIX}/api/suggestions/v1/popular-suggestions/",
            params={
                "searchTerms": "",
                "storefrontId": self.storefront_id,
                "language": self.language,
                "channelId": self.channel_id,
            },
        )

    def get_just_for_you(self, data_version_key: str = "singleProducts_JFY_Original") -> Any:
        """Fetch the 'Just For You' product feed."""
        return self._request(
            "GET",
            f"{self.SEARCH_PREFIX}/api/just-for-you/v1/products",
            params={"dataVersionKey": data_version_key, "channelId": self.channel_id},
        )

    # --------------------------------------------------------- product detail

    def get_product_component(
        self,
        content_id: int | str,
        *,
        campaign_id: int | None = None,
        listing_id: str | None = None,
        merchant_name: str | None = None,
        max_sale_limit: int | None = None,
    ) -> Any:
        """Fetch product descriptions/FAQ via ``component-read``."""
        params: dict[str, Any] = {"channelId": self.channel_id}
        if campaign_id is not None:
            params["campaignId"] = campaign_id
        if listing_id:
            params["listingId"] = listing_id
        if merchant_name:
            params["merchantName"] = merchant_name
        if max_sale_limit is not None:
            params["maxSaleLimit"] = max_sale_limit
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/component-read/component/{content_id}",
            params=params,
            headers={
                "x-agentname": "StorefrontProductGateway",
                "x-web-req-source": "StorefrontProductGateway",
            },
        )

    def get_product_description(self, content_id: int | str) -> Any:
        """Fetch the product description HTML via ``html-content``."""
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/html-content/{content_id}",
            params=self._locale_params(),
            headers={
                "x-agentname": "StorefrontProductGateway",
                "x-web-req-source": "StorefrontProductGateway",
            },
        )

    def get_product_reviews(
        self,
        content_id: int | str,
        *,
        page: int = 0,
        page_size: int = 5,
        order: str | None = None,
        order_by: str | None = None,
    ) -> Any:
        """Fetch detailed product reviews."""
        params: dict[str, Any] = {
            "contentId": content_id,
            "page": page,
            "pageSize": page_size,
            "channelId": self.channel_id,
        }
        if order:
            params["order"] = order
        if order_by:
            params["orderBy"] = order_by
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/review-read/product-reviews/detailed",
            params=params,
            web_req_source="StorefrontProductGateway",
        )

    def get_product_vas(
        self,
        *,
        category_id: int,
        brand_id: int,
        seller_id: int,
        selling_price: float | int,
        attributes: Sequence[Mapping[str, Any]] | None = None,
    ) -> Any:
        """Fetch value-added services (insurance/warranty) for a product."""
        return self._request(
            "POST",
            f"{self.PRODUCT_PREFIX}/api/vas/",
            params={
                "storefrontId": self.storefront_id,
                "language": self.language,
                "channelId": self.channel_id,
            },
            json_body={
                "categoryId": category_id,
                "brandId": brand_id,
                "sellerId": seller_id,
                "sellingPrice": selling_price,
                "attributes": list(attributes or []),
            },
            web_req_source="StorefrontProductGateway",
        )

    def get_product_delivery_date(
        self,
        content_id: int | str,
        item_number: int | str,
        *,
        winner_listing_id: str | None = None,
        city_id: int = 133,
        district_id: int = 54,
    ) -> Any:
        """Fetch delivery date estimate for a specific product item."""
        params: dict[str, Any] = {
            "channelId": self.channel_id,
            "userCityId": city_id,
            "userDistrictId": district_id,
            "locationSource": "location",
        }
        if winner_listing_id:
            params["winnerListingId"] = winner_listing_id
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/delivery-date-content/v2/delivery-date/{content_id}/itemNumber/{item_number}",
            params=params,
            web_req_source="StorefrontProductGateway",
        )

    def get_product_installment(
        self,
        *,
        amount: float | int,
        total_amount: float | int,
        category_id: int,
        category_ids: str | None = None,
        cod_eligible: bool = True,
        client_page: str = "PDP",
        is_user_ty_plus_active: bool = False,
    ) -> Any:
        """Fetch installment options for a product price/category."""
        params: dict[str, Any] = {
            "amount": amount,
            "totalAmount": total_amount,
            "categoryId": category_id,
            "categoryIds": category_ids or str(category_id),
            "codEligible": str(cod_eligible).lower(),
            "clientPage": client_page,
            "isUserTyPlusActive": str(is_user_ty_plus_active).lower(),
            "groupTagIds": "",
            "channelId": self.channel_id,
        }
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/installment/",
            params=params,
            web_req_source="StorefrontProductGateway",
        )

    def get_slicing_attributes(
        self, product_group_id: int | str, content_id: int | str
    ) -> Any:
        """Fetch slicing attributes for a product group."""
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/slicing-attributes/product-group/{product_group_id}/slicing-attributes",
            params={"contentId": content_id, "channelId": self.channel_id},
            web_req_source="StorefrontProductGateway",
        )

    def get_reco_engine(
        self,
        zone_id: int | str,
        content_id: int | str,
        *,
        page: int = 0,
        size: int = 8,
        culture: str = "tr-TR",
        category_id: int | None = None,
        root_category_id: int | None = None,
        web_category_id: int | None = None,
        root_web_category_id: int | None = None,
        brand_id: int | None = None,
        user_gender_id: int | None = None,
    ) -> Any:
        """Fetch recommendation zone products for a content ID."""
        params: dict[str, Any] = {
            "page": page,
            "size": size,
            "culture": culture,
            "channelId": self.channel_id,
        }
        optional = {
            "categoryId": category_id,
            "rootCategoryId": root_category_id,
            "webCategoryId": web_category_id,
            "rootWebCategoryId": root_web_category_id,
            "brandId": brand_id,
            "userGenderId": user_gender_id,
        }
        params.update({k: v for k, v in optional.items() if v is not None})
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/reco-engine/{zone_id}/{content_id}",
            params=params,
            web_req_source="StorefrontProductGateway",
        )

    def get_merchant_questions(
        self,
        content_id: int | str,
        *,
        page: int = 0,
        size: int = 4,
        fulfilment_type: str = "mp",
    ) -> Any:
        """Fetch answered merchant Q&A for a product."""
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/merchant-questions/content/{content_id}/answered",
            params={
                "fulfilmentType": fulfilment_type,
                "excludeTag": "false",
                "page": page,
                "size": size,
                "isMobile": "false",
                "channelId": self.channel_id,
            },
            web_req_source="StorefrontProductGateway",
        )

    def get_pdp_social_proof(self, content_ids: Sequence[int | str]) -> Any:
        """Fetch social proof for product-detail content IDs."""
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/social-proof/",
            params={
                "contentIds": ",".join(str(item) for item in content_ids),
                "channelId": self.channel_id,
            },
            web_req_source="StorefrontProductGateway",
        )

    def get_stamps(
        self,
        tag_ids: Sequence[int | str],
        *,
        client: str | None = None,
        platform: str = "web",
    ) -> Any:
        """Fetch badge/stamp definitions for tag IDs."""
        params: dict[str, Any] = {
            "tagIds": ",".join(str(item) for item in tag_ids),
            "platform": platform,
            "channelId": self.channel_id,
        }
        if client:
            params["client"] = client
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/stamps/",
            params=params,
            web_req_source="StorefrontProductGateway",
        )

    def get_currencies(self, culture: str = "tr-TR") -> Any:
        """Fetch storefront currency metadata."""
        return self._request(
            "GET",
            f"{self.PRODUCT_PREFIX}/api/currencies",
            params={
                "storefrontId": self.storefront_id,
                "culture": culture,
                "channelId": self.channel_id,
            },
            web_req_source="StorefrontProductGateway",
        )

    # ------------------------------------------------------ supporting widgets

    def get_datalayer_info(self) -> Any:
        """Fetch account datalayer info used by the web shell."""
        return self._request(
            "GET",
            f"{self.ACCOUNT_PREFIX}/api/user/datalayer-info",
            params={"channelId": self.channel_id},
        )

    def post_in_app_marketing_data(self, payload: Mapping[str, Any]) -> Any:
        """Submit in-app marketing tracking payload."""
        return self._request(
            "POST",
            f"{self.BROWSING_PREFIX}/api/in-app-marketing/data",
            params={"channelId": self.channel_id},
            json_body=dict(payload),
        )

    def get_seo_internal_linking(
        self,
        *,
        path: str = "",
        page_type: str = "productdetail",
        platform: str = "WEB",
    ) -> Any:
        """Fetch internal SEO linking data for a page."""
        return self._request(
            "GET",
            f"{self.SEO_PREFIX}/internal-linking-seo/{path}",
            params={
                "__renderMode": "stream",
                "platform": platform,
                "withoutPathname": "true" if not path else "",
                "pageType": page_type,
                **self._locale_params(),
                "tld": ".com",
                "subPathStrategy": "no-subpath",
            },
        )

    def get_sidebar_basket(self, path: str = "") -> Any:
        """Fetch sidebar basket data via the stream slot endpoint."""
        return self._request(
            "GET",
            f"{self.CHECKOUT_PREFIX}/sidebar-basket/{path}",
            params={
                "__renderMode": "stream",
                "if": "true",
                **self._locale_params(),
                "tld": ".com",
                "subPathStrategy": "no-subpath",
            },
        )


# ------------------------------------------------------------ convenience API

_DEFAULT_CLIENT: TrendyolClient | None = None


def get_client() -> TrendyolClient:
    """Return a shared client instance configured from the sibling ``.env``."""
    global _DEFAULT_CLIENT
    if _DEFAULT_CLIENT is None:
        _DEFAULT_CLIENT = TrendyolClient()
    return _DEFAULT_CLIENT


def search_products(query: str, **kwargs: Any) -> dict[str, Any]:
    """Search products by keyword."""
    return get_client().search_products(query, **kwargs)


def list_category_products(path_model: str, **kwargs: Any) -> dict[str, Any]:
    """List products for a category path model."""
    return get_client().list_category_products(path_model, **kwargs)


def get_search_aggregations(**kwargs: Any) -> dict[str, Any]:
    """Fetch search/category filter aggregations."""
    return get_client().get_search_aggregations(**kwargs)


def get_color_variants(product_group_ids: Sequence[int | str]) -> Any:
    """Fetch color variants for product group IDs."""
    return get_client().get_color_variants(product_group_ids)


def post_social_proof(contents: Sequence[Mapping[str, Any]]) -> Any:
    """Fetch social proof counters."""
    return get_client().post_social_proof(contents)


def get_product_component(content_id: int | str, **kwargs: Any) -> Any:
    """Fetch product description component."""
    return get_client().get_product_component(content_id, **kwargs)


def get_product_reviews(content_id: int | str, **kwargs: Any) -> Any:
    """Fetch detailed product reviews."""
    return get_client().get_product_reviews(content_id, **kwargs)


def get_product_vas(**kwargs: Any) -> Any:
    """Fetch value-added services for a product."""
    return get_client().get_product_vas(**kwargs)


def get_popular_suggestions() -> Any:
    """Fetch popular search suggestions."""
    return get_client().get_popular_suggestions()


def reauthenticate() -> bool:
    """Refresh the default client's cookies/tokens."""
    return get_client().reauthenticate()


def main() -> None:
    """Run a small live demonstration of the main captured endpoints."""
    client = get_client()
    try:
        search = client.search_products("laptop", page=1)
        products = search.get("products", [])
        total = search.get("pagination", {}).get("total")
        print(f"search 'laptop': {len(products)} products on page 1, {total} total")

        aggregations = client.get_search_aggregations(query="laptop")
        print(f"aggregations: {len(aggregations.get('aggregation', []))} filter groups")

        category = client.list_category_products("laptop-x-c103108", page=1)
        print(
            f"category laptop-x-c103108: {len(category.get('products', []))} products, "
            f"{category.get('pagination', {}).get('total')} total"
        )

        content_id = 898892648
        component = client.get_product_component(content_id)
        print(f"product {content_id} component success: {component.get('isSuccess')}")

        reviews = client.get_product_reviews(content_id, page_size=5)
        print(f"product {content_id} reviews keys: {list(reviews.keys())[:8]}")
    except TrendyolAPIError as exc:
        print(f"Trendyol API error: {exc}")
        raise SystemExit(1) from exc


if __name__ == "__main__":
    main()
