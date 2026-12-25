# GitHub Actions → JSON akışı → Mobil uygulama

Sunucusuz, tamamen ücretsiz çalışma modeli: GitHub Actions pazaryeri API'lerini
(Trendyol, Hepsiburada, Trendyolmilla, ileride diğerleri) tarar, sonucu `feed/latest.json` dosyasına
yazar, GitHub Pages üzerinden yayınlar. Android uygulaması yalnızca bu statik JSON'u okur.

## Akış

```mermaid
flowchart LR
    GH[GitHub Actions<br/>cron: 30 dk] --> API[Trendyol + Hepsiburada + Trendyolmilla API]
    GH --> JSON[feed/latest.json<br/>+ state.json]
    JSON --> PAGES[GitHub Pages<br/>https://kullanici.github.io/repo/latest.json]
    PAGES --> APP[Android uygulaması<br/>Retrofit/OkHttp → Room → Compose]
```

## Dosyalar

| Dosya | Görev |
| --- | --- |
| `finder/__main__.py` | CLI: `python -m finder` — tüm kaynakları tarar, feed'i yazar |
| `finder/scanner.py` | Tarama döngüsü, state/geçmiş yönetimi, birleşik feed üretimi |
| `finder/storage.py` | Neon (Postgres) senkronizasyonu — `NEON_DATABASE_URL` varsa çalışır |
| `finder/migrate.py` + `migrations/001_init.sql` | Neon şemasını uygular (`python -m finder.migrate`) |
| `finder/models.py` | Tüm kaynakların ortak `Deal` modeli |
| `finder/sources/*.py` | Pazaryeri adaptörleri (`trendyol.py`, `hepsiburada.py`, `trendyolmilla.py`) |
| `finder/sources/__init__.py` | Kaynak kayıt defteri (`SOURCES`) |
| `trendyol-api/api_client.py` | Trendyol API istemcisi (çerez gerekmez); Trendyolmilla da aynı istemciyi `channelId=8` + kendi gateway'i ile kullanır |
| `hepsiburada-api/api_client.py` | Hepsiburada API istemcisi (`httpcloak` gerekir) |
| `trendyol-api/discount_report.py`, `hepsiburada-api/discount_report.py` | Tek seferlik rapor üreticiler (yerel kullanım) |
| `.github/workflows/scan.yml` | 30 dakikalık cron, feed commit'i ve Pages deploy'u |
| `feed/state.json` | Ürün başına kalıcı geçmiş: ilk görülme, en düşük/en yüksek fiyat, fiyat geçmişi, indirim dönemleri |
| `feed/stats.json` | Kaynak bazlı özet metrikler (en iyi indirimler, fiyat düşüşleri, ortalamalar) |
| `feed/history/<source>/<id>.json` | Ürün başına fiyat geçmişi + analiz (uygulamada grafik için) |

## Yeni pazaryeri ekleme

1. `finder/sources/<site>.py` içinde `Source` sınıfından türeyen bir adaptör yaz:
   `search(queries, pages, delay, min_discount) -> list[Deal]` ve
   `describe(deal) -> (text, iframe_url)`.
2. `finder/sources/__init__.py` içindeki `SOURCES` sözlüğüne ekle.
3. Gerekirse kaynak klasörünü (`<site>-api/api_client.py`) ve `pip` bağımlılığını workflow'a ekle.

## Kurulum adımları

1. GitHub'da **public** bir depo oluştur (public repolarda Actions dakikaları sınırsız).
   ```bash
   git init
   git add .
   git commit -m "initial"
   git branch -M main
   git remote add origin https://github.com/<kullanici>/<repo>.git
   git push -u origin main
   ```
   > `trendyol-api/.env` ve `hepsiburada-api/.env` zaten `.gitignore`'da; çerezler repoya girmez.
2. Depo → **Settings → Pages → Build and deployment → Source: GitHub Actions**.
3. **Actions → Scan marketplace deals → Run workflow** ile ilk çalıştırmayı elle başlat.
4. Yayın adresi:
   `https://<kullanici>.github.io/<repo>/latest.json`
5. Mobil uygulamada bu URL'den çek:
   ```kotlin
   @GET("latest.json")
   suspend fun feed(): DealFeedDto  // baseUrl = "https://<kullanici>.github.io/<repo>/"
   ```

## Feed şeması (`latest.json`)

```json
{
  "schema_version": 3,
  "generated_at": "2026-12-25T08:30:00+00:00",
  "sources": ["trendyol", "hepsiburada", "trendyolmilla"],
  "stats": {
    "deal_count": 150,
    "verified_count": 78,
    "by_source": {
      "trendyol": { "deal_count": 106, "verified_count": 78 },
      "hepsiburada": { "deal_count": 44, "verified_count": 0 }
    }
  },
  "deals": [
    {
      "source": "trendyol",
      "id": "1180513610",
      "name": "Kadın Haki Düğüm Detaylı Kapaklı Çapraz Çanta Günlük Omuz Çantası",
      "brand": "PurpleART",
      "category": "Omuz Çantası",
      "url": "https://www.trendyol.com/...",
      "price": 199.9,
      "old_price": 599.9,
      "discount_pct": 66.7,
      "lowest_window": 14,
      "trust_signals": ["Son 14 Günün En Düşük Fiyatı", "Süper Fırsat Ürünü", "super-deal"],
      "rating": 4.17,
      "rating_count": 30,
      "merchant": "512256",
      "sponsored": false,
      "query": "çanta",
      "images": [
        "https://cdn.dsmcdn.com/mnresize/400/-/ty.../1_org_zoom.jpg"
      ],
      "description": "Purpleart Haki Düğüm Detaylı Şık Çapraz Omuz Çantası ...",
      "description_iframe": null,
      "verified": true,
      "first_seen": "2026-12-25T08:30:00+00:00",
      "lowest_price": 199.9,
      "highest_price": 599.9,
      "previous_price": null,
      "history": [
        {
          "at": "2026-12-25T08:30:00+00:00",
          "price": 199.9,
          "old_price": 599.9,
          "discount_pct": 66.7,
          "verified": true,
          "trust_signals": ["Son 14 Günün En Düşük Fiyatı", "Süper Fırsat Ürünü", "super-deal"]
        }
      ],
      "episodes": [
        { "started_at": "2026-12-25T08:30:00+00:00", "ended_at": null, "max_discount_pct": 66.7, "last_seen_at": "2026-12-25T08:30:00+00:00" }
      ],
      "analysis": {
        "all_time_low": 199.9,
        "all_time_high": 599.9,
        "avg_price": 199.9,
        "price_changes": 1,
        "discount_count": 1,
        "active_discount": true,
        "avg_discount_pct": 66.7,
        "max_discount_pct": 66.7,
        "last_discount_at": "2026-12-25T08:30:00+00:00"
      }
    }
  ]
}
```

- `source`: `"trendyol"`, `"hepsiburada"` veya `"trendyolmilla"` (yeni kaynaklar eklenecek).
- `id`: kaynak içi tekil kimlik (Trendyol `contentId`, Hepsiburada `sku`).
- `verified`: kaynağın kendi doğrulama sinyali var mı (``true`` → "gerçek indirim"). Trendyol'da "Son N Günün En Düşük Fiyatı" vb. etiketlerle hesaplanır; Hepsiburada arama API'sinde böyle etiket yok, bu yüzden Hepsiburada ürünlerinde `false` gelir.
- `images`: ürün görselleri (tam boy CDN URL'leri; liste ilk 5-10 görseli içerir).
- `description`: ürün açıklaması (düz metin; Trendyol `html-content`, Hepsiburada `ProductDescription` ucundan).
- `description_iframe`: bazı Trendyol ürünlerinde açıklama iframe içinde gelir; bu durumda iframe URL'si, metin boş kalır (uygulamada WebView ile gösterilebilir).
- `history`: son 30 fiyat/etiket değişimi (her kayıt: `at, price, old_price, discount_pct, verified, trust_signals`).
- `episodes`: doğrulanmış indirim dönemleri; ürün "gerçek indirim" listesine girdiğinde açılır (`started_at`), doğrulama bitince kapanır (`ended_at`).
- `analysis`: geçmişten hesaplanan metrikler — `all_time_low/high`, `avg_price`, `price_changes`, `discount_count`, `active_discount`, `avg_discount_pct`, `max_discount_pct`, `last_discount_at`.
- `schema_version`: ileride alan değişirse uygulama geriye dönük uyum sağlar.

## Ek çıktılar

- `stats.json` — kaynak bazlı özet: `totals` (deal_count, verified_count, products_tracked, avg_discount_pct, price_drop_count), `by_source` (deals, verified, avg/max indirim, ortalama puan), `top_discounts` (ilk 10), `price_drops` (bu taramada fiyatı düşenler).
- `history/<source>/<id>.json` — ürün başına tam geçmiş: `history`, `episodes`, `analysis`.
- `state.json` — tüm ürünlerin kalıcı kaydı (feed dışındaki ürünler dahil); her kayıtta `first_seen`, `last_seen`, `lowest_price`, `highest_price`, `history`, `episodes`, `analysis`.

## Bilinmesi gerekenler

| Konu | Durum / çözüm |
| --- | --- |
| Cron gecikmesi | GitHub zamanlanmış işleri 5-15 dk geciktirebilir; kabul edilebilir |
| 60 gün kuralı | Etkileşimsizlikte scheduled workflow otomatik kapanır; feed commit'leri etkinlik sayar |
| Rate limit | `python -m finder` varsayılanı: kategori başına 1 sayfa, 1.5 sn bekleme; kaynak başına indirim eşiği (Trendyol %10, Hepsiburada %5, Trendyolmilla %10); her kaynağın kendi `default_queries` listesi olabilir |
| IP blok riski | GitHub runner IP'leri bazen engellenebilir; ilk run'ın log'una bak. Sorun olursa: yerel makinede aynı script cron/Task Scheduler ile çalıştırılır |
| Public repo | Feed ve `state.json` herkese açık olur; yalnızca ürün/fiyat verisi içerir |
| Özel repo | Private repolarda aylık 2.000 ücretsiz dakika var; 30 dk'lık cron 1.440 dk tutar (sınıra yakın) |
| Sonuç gösterimi | Uygulama yalnızca okur; filtreleme/sıralama istemcide yapılır |

## Öneri

- Tarama GitHub Actions'ta (7/24, cihaz bağımsız).
- Android uygulaması: `feed/latest.json`'u WorkManager ile günde birkaç kez çeker,
  Room'a yazar, filtreleri cihazda uygular, takipteki ürünlerde fiyat düşüşü olunca
  yerel bildirim gösterir.
- Yerel `discount_report.py` yalnızca rapor/inceleme için arada bir çalıştırılır.
