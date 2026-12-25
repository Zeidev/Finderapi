# Trendyol API Client

Typed `requests` client for the general storefront APIs captured from browser network traffic on `https://www.trendyol.com` (search, category listing, product detail, reviews, aggregations, suggestions and supporting widgets).

## Setup

```bash
pip install requests
cp .env.example .env
# Fill in TRENDYOL_COOKIE_HEADER (and optional tokens) in .env
python api_client.py
```

`.env` sits next to `api_client.py` and is loaded automatically in a few lines via `_load_dotenv()`; it is listed in `.gitignore`. **Never commit `.env` or paste real cookie/token values into code or docs.**

### Environment variables

| Variable | Meaning |
| --- | --- |
| `TRENDYOL_BASE_URL` | API gateway base, default `https://apigw.trendyol.com` |
| `TRENDYOL_WEB_URL` | Storefront origin, default `https://www.trendyol.com` |
| `TRENDYOL_USER_AGENT` | Normal desktop Chrome UA (headless UAs are blocked by Cloudflare) |
| `TRENDYOL_ORIGIN`, `TRENDYOL_REFERER`, `TRENDYOL_ACCEPT_LANGUAGE` | Browser headers required for CORS |
| `TRENDYOL_STOREFRONT_ID`, `TRENDYOL_COUNTRY_CODE`, `TRENDYOL_LANGUAGE`, `TRENDYOL_CHANNEL_ID` | Locale parameters (`1`, `TR`, `tr`, `1`) |
| `TRENDYOL_BAGGAGE` | Observability baggage header captured from requests |
| `TRENDYOL_COOKIE_HEADER` | Full `Cookie` header captured from an `apigw.trendyol.com` request |
| `TRENDYOL_CSRF_SECRET`, `TRENDYOL_ANON_USER_ID` | Individual session values from the cookie header |
| `TRENDYOL_ACCESS_TOKEN`, `TRENDYOL_REFRESH_TOKEN`, `TRENDYOL_REFRESH_URL` | Optional authenticated refresh flow |

To refresh cookies: open Trendyol in your browser, copy the `Cookie` header from any `apigw.trendyol.com` request in DevTools → Network, and replace `TRENDYOL_COOKIE_HEADER` in `.env`.

### Automatic re-authentication

`TrendyolClient.reauthenticate()` runs automatically once on HTTP 401/403/429 or a Cloudflare/bot-block response, then retries the request:

1. If `TRENDYOL_REFRESH_URL` and `TRENDYOL_REFRESH_TOKEN` are set, it POSTs `{"refreshToken": ...}` and updates `TRENDYOL_ACCESS_TOKEN` / `TRENDYOL_REFRESH_TOKEN`.
2. Otherwise it reloads `TRENDYOL_WEB_URL` to collect fresh Cloudflare cookies, then re-applies the stable cookies from `TRENDYOL_COOKIE_HEADER`.

No login or token-refresh endpoints were observed in the anonymous browsing capture, so the homepage cookie-renewal path is the default.

### Bot-detection fallback order

If direct `requests` calls are blocked, escalate in this order: `httpcloak` → fetch through the browser via Playwright CDP → full Playwright browser automation. A normal desktop Chrome `User-Agent` (not `HeadlessChrome`) is required.

## Captured endpoints

Base: `https://apigw.trendyol.com`

| Method | Path | Client method | Purpose |
| --- | --- | --- | --- |
| GET | `/discovery-sfint-search-service/api/search/v2/products` | `search_products`, `list_category_products` | Keyword search (`pathModel=sr`, `q=...`) or category listing (`pathModel=<slug>-x-<cat>`), paginated with `pi` |
| GET | `/discovery-sfint-search-service/api/search/v1/aggregations` | `get_search_aggregations` | Filter groups (brand, price, attributes) for a query or category |
| GET | `/discovery-sfint-search-service/api/search/v1/color-variants` | `get_color_variants` | Color variants for `productGroupIds` |
| POST | `/discovery-sfint-search-service/api/social-proof/v1` | `post_social_proof` | Basket/favorite/view counters for content + listing IDs |
| POST | `/discovery-sfint-search-service/api/delivery-date-bulk/v1/contents` | `post_delivery_date_bulk` | Bulk delivery-date estimates |
| GET | `/discovery-sfint-search-service/api/suggestions/v1/popular-suggestions/` | `get_popular_suggestions` | Popular search suggestions |
| GET | `/discovery-sfint-search-service/api/just-for-you/v1/products` | `get_just_for_you` | Personalized product feed |
| GET | `/discovery-storefront-trproductgw-service/api/component-read/component/{contentId}` | `get_product_component` | Product descriptions, campaigns, FAQs |
| GET | `/discovery-storefront-trproductgw-service/api/review-read/product-reviews/detailed` | `get_product_reviews` | Detailed product reviews |
| POST | `/discovery-storefront-trproductgw-service/api/vas/` | `get_product_vas` | Insurance / extended warranty offers |
| GET | `/discovery-storefront-trproductgw-service/api/delivery-date-content/v2/delivery-date/{contentId}/itemNumber/{itemNumber}` | `get_product_delivery_date` | Delivery estimate for one item |
| GET | `/discovery-storefront-trproductgw-service/api/installment/` | `get_product_installment` | Installment options |
| GET | `/discovery-storefront-trproductgw-service/api/slicing-attributes/product-group/{id}/slicing-attributes` | `get_slicing_attributes` | Product-group slicing attributes |
| GET | `/discovery-storefront-trproductgw-service/api/reco-engine/{zone}/{contentId}` | `get_reco_engine` | Recommendation zones |
| GET | `/discovery-storefront-trproductgw-service/api/merchant-questions/content/{contentId}/answered` | `get_merchant_questions` | Answered seller Q&A |
| GET | `/discovery-storefront-trproductgw-service/api/social-proof/` | `get_pdp_social_proof` | PDP social proof |
| GET | `/discovery-storefront-trproductgw-service/api/stamps/` | `get_stamps` | Badge/stamp definitions |
| GET | `/discovery-storefront-trproductgw-service/api/currencies` | `get_currencies` | Currency metadata |
| GET | `/discovery-sfint-account-service/api/user/datalayer-info` | `get_datalayer_info` | Account datalayer info |
| POST | `/discovery-sfint-browsing-service/api/in-app-marketing/data` | `post_in_app_marketing_data` | In-app marketing payload |
| GET | `/discovery-storefrontmarketing-seo-gateway-service/internal-linking-seo/{path}` | `get_seo_internal_linking` | Internal SEO links |
| GET | `/discovery-sfint-checkout-service/sidebar-basket/{path}` | `get_sidebar_basket` | Sidebar basket stream slot |

## Example

```python
from api_client import TrendyolClient, TrendyolAPIError

client = TrendyolClient()
try:
    result = client.search_products("laptop", page=2)
    print(result["pagination"]["total"], len(result["products"]))

    category = client.list_category_products("laptop-x-c103108")
    filters = client.get_search_aggregations(path_model="laptop-x-c103108")
    detail = client.get_product_component(898892648)
    reviews = client.get_product_reviews(898892648, page_size=5)
except TrendyolAPIError as exc:
    print(f"HTTP {exc.status_code}: {exc}")
```

Module-level helpers (`search_products`, `list_category_products`, `get_search_aggregations`, `get_product_component`, `get_product_reviews`, `reauthenticate`, etc.) wrap a shared client from `get_client()`.

`python api_client.py` prints counts from search, aggregations, category listing, and product detail/reviews.
