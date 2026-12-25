# Hepsiburada API İstemcisi

`hepsiburada.com` üzerinden yakalanan arama/listeleme ve ürün detay API uçlarını kullanan, tipli Python `requests` istemcisi.

## Kurulum

```bash
pip install requests httpcloak
```

`httpcloak`, Hepsiburada'nın Akamai TLS parmak izi / bot korumasını aşmak için gereklidir. Kurulu değilse istemci düz `requests.Session` ile çalışmayı dener; bu durumda 403 alınabilir.

## Yapılandırma (`.env`)

İstemcinin yanındaki `.env` dosyası otomatik yüklenir. Tüm anahtarlar `HEPSIBURADA_` önekiyle başlar; kimlik bilgileri/cookie/token'lar kodda **asla** bulunmaz.

| Anahtar | Açıklama |
| --- | --- |
| `HEPSIBURADA_COOKIE` | Tarayıcıdan alınan `.hepsiburada.com` Cookie başlığı (`_abck`, `bm_sz` dahil) |
| `HEPSIBURADA_X_ANON_ID` | `x-anon-id` / `hbus_anonymousId` değeri |
| `HEPSIBURADA_X_LEO_ANON_ID` | `x-leo-anon-id` değeri |
| `HEPSIBURADA_USER_AGENT` | Tarayıcı User-Agent |
| `HEPSIBURADA_PRESET` | `httpcloak` tarayıcı profili (örn. `chrome-143`) |
| `HEPSIBURADA_PROXY` | İsteğe bağlı proxy URL |
| `HEPSIBURADA_TIMEOUT` | İstek zaman aşımı (saniye) |

Başlangıç için `.env.example` dosyasını `.env` olarak kopyalayın. Anonim ID'ler boşsa otomatik üretilir; 401/403 yanıtında istemci ana sayfadan yeni oturum/cookie alıp isteği bir kez yeniden dener (otomatik re-auth/refresh).

## Yakalanan API Uçları

| İşlev | Uç | Açıklama |
| --- | --- | --- |
| `search_products(q, page, size)` | `GET https://blackgate.hepsiburada.com/moriaapi/api/product?page=&pageType=Search&q=&size=` | Arama sonuçları / ürün listeleme |
| `get_product_detail(sku, merchant)` | `GET https://www.hepsiburada.com/api/v1/productDetail/sku/{sku}?merchant=` | Fiyat, eski fiyat, indirim, görseller, link |
| `get_product_listings(sku)` | `GET https://www.hepsiburada.com/api/v1/product/listings/{sku}` | Satıcı teklifleri |
| `get_product_description(sku, link)` | `GET https://hermesapi.hepsiburada.com/ProductDescription?Sku=` (+ ürün sayfası SSR `window.SF.PRODUCTDESCRIPTION` yedeği) | Ürün açıklaması (HTML + düz metin) |

Listeleme isteğinde `x-client-id: MoriaDesktop`, `x-anon-id`, `x-leo-anon-id` başlıkları; detay isteğinde `Referer` ve oturum cookie'leri kullanılır.

## Kullanım

```bash
python api_client.py
```

```python
from api_client import HepsiburadaClient

with HepsiburadaClient() as client:
    page = client.search_products("iphone", page=1, size=36)
    for item in page.items:
        print(item.name, item.price, item.original_price, item.discount_rate, item.images, item.link)

    detail = client.get_product_detail(page.items[0].sku)
    print(detail.price, detail.original_price, detail.discount_rate)
    print(detail.images, detail.description, detail.link)
```

Dönen tipler: `SearchPage`, `SearchResultItem`, `ProductDetail` (fiyat, eski fiyat, indirim oranı, görseller, açıklama ve link alanlarıyla). Hatalar `HepsiburadaError`, `HepsiburadaAuthError`, `HepsiburadaNotFoundError` olarak fırlatılır.
