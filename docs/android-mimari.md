# Trendyol İndirim Yakalama — Android (Kotlin + Jetpack Compose + Material 3) Mimarisi

Bu belge, `trendyol-api/` altındaki Python tarayıcısının bulduğu verileri (API sözleşmesi,
doğrulama kuralları) tamamen ücretsiz çalışan bir Android uygulamasına taşımanın mimarisini
tanımlar. Sunucu, VPS ya da API anahtarı gerekmez: Trendyol arama API'si anonim olarak
çalışıyor.

## 1. Ürün özeti

- **Amaç:** Trendyol'da "gerçek indirime" girmiş ürünleri bulmak, takip etmek ve bildirmek.
- **"Gerçek indirim":** üzeri çizili eski fiyat + `discount_pct >= eşik` + Trendyol'un kendi
  doğrulama sinyalı (`Son 30/14/10 Günün En Düşük Fiyatı`, `Geçen Yıldan Düşük Fiyatlar`,
  `Bugün Fiyatı Düşenler`, `Süper/Büyük Fırsat Ürünü`, `dealBadge: super-deal`) + puan/yorum eşiği.
- **Ek doğrulama:** uygulamanın kendi Room veritabanındaki fiyat snapshot'ları sayesinde
  "önceki taramaya göre düştü mü / son N günün en düşüğü mü" kontrolü.

## 2. Teknoloji yığını (hepsi ücretsiz / açık kaynak)

| Katman | Seçim |
| --- | --- |
| Dil / UI | Kotlin, Jetpack Compose, Material 3 (Material You dinamik renk) |
| Navigasyon | Navigation Compose |
| Ağ | Retrofit + OkHttp + kotlinx.serialization |
| Yerel veri | Room (SQLite), DataStore (ayarlar) |
| Arka plan | WorkManager (`PeriodicWorkRequest`, min 15 dk) |
| Bildirim | NotificationCompat + `POST_NOTIFICATIONS` (Android 13+) |
| Görsel | Coil (`AsyncImage`) |
| Grafik | Compose Canvas / Vico (fiyat geçmişi) |
| DI | Hilt (opsiyonel; küçük proje için manuel DI de yeterli) |

## 3. Katman yapısı

```mermaid
flowchart TB
    UI[Compose ekranları<br/>DealsScreen / DetailScreen / WatchScreen / SettingsScreen] --> VM[ViewModel + UiState]
    VM --> REPO[DealRepository]
    REPO --> NET[TrendyolApi<br/>Retrofit]
    REPO --> DB[(Room: products, price_snapshots, watched)]
    WORK[ScanWorker<br/>WorkManager] --> NET
    WORK --> DB
    WORK --> RULES[DealJudge]
    RULES --> NOTIF[Notification]
    WORK --> NOTIF
```

Gradle modülleri (başlangıçta tek modül de olur):

```
:app            — MainActivity, navigation, DI
:core:network   — TrendyolApi, DTO'lar, OkHttp interceptor
:core:database  — Room entity, DAO, AppDatabase
:core:designsystem — Material 3 tema, tipografi, ortak bileşenler
:feature:deals  — fırsat listesi, filtreler
:feature:detail — ürün detayı, fiyat geçmişi
:feature:watch  — takip edilenler, bildirimler
:feature:settings — eşikler, kategoriler
```

## 4. Ağ katmanı

### 4.1 İstek

```
GET https://apigw.trendyol.com/discovery-sfint-search-service/api/search/v2/products
```

Zorunlu query parametreleri:

| Parametre | Değer |
| --- | --- |
| `q` | arama terimi (`laptop`) |
| `pathModel` | `sr` (arama) veya `laptop-x-c103108` (kategori) |
| `pi` | sayfa (1..n) |
| `initialSearchText` | arama terimi |
| `searchStrategy` | `DEFAULT` |
| `isTyPlusIncluded` | `false` |
| `storefrontId` / `countryCode` / `language` / `channelId` | `1` / `TR` / `tr` / `1` |
| `tag` (opsiyonel) | `kirmizi_kampanya_urunu` (Süper Avantajlı), `turuncu_kampanya_urunu`, `sari_kampanya_urunu` |

Header'lar (çerez gerekmez):

```
User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) ... Chrome/131 Safari/537.36
Accept: */*
Accept-Language: tr-TR,tr;q=0.9
Origin: https://www.trendyol.com
Referer: https://www.trendyol.com/
x-web-req-host: www.trendyol.com
```

### 4.2 Kotlin DTO ve servis

```kotlin
@Serializable
data class SearchResponse(
    val products: List<ProductDto> = emptyList(),
    val pagination: PaginationDto? = null,
)

@Serializable
data class ProductDto(
    val contentId: Long,
    val title: TitleDto,
    val price: PriceDto,
    val url: String,
    val category: CategoryDto? = null,
    val rating: RatingDto? = null,
    val labels: LabelsDto? = null,
    val tagDetails: List<TagDto> = emptyList(),
)

@Serializable data class TitleDto(val name: String, val brand: String? = null)
@Serializable data class CategoryDto(val name: String? = null)
@Serializable data class RatingDto(val average: Double? = null, val totalCount: Int = 0)
@Serializable data class TagDto(val displayName: String? = null, val tag: String? = null)

@Serializable
data class PriceDto(val sanitizedPrice: SanitizedPriceDto? = null)

@Serializable
data class SanitizedPriceDto(
    val finalPrice: MoneyDto? = null,
    val strikeThroughPrice: StrikeDto? = null,
)

@Serializable data class MoneyDto(val value: Double? = null)
@Serializable data class StrikeDto(
    val value: Double? = null,
    val discountPercentage: MoneyDto? = null,
)

@Serializable
data class LabelsDto(
    val dealBadge: String? = null,
    val topLabels: List<TopLabelDto> = emptyList(),
)

@Serializable data class TopLabelDto(val type: String? = null, val label: LabelValueDto? = null)
@Serializable data class LabelValueDto(val name: String? = null, val value: String? = null)
```

```kotlin
interface TrendyolApi {
    @GET("discovery-sfint-search-service/api/search/v2/products")
    suspend fun search(
        @Query("q") query: String,
        @Query("pathModel") pathModel: String = "sr",
        @Query("pi") page: Int = 1,
        @Query("initialSearchText") initialSearchText: String = query,
        @Query("searchStrategy") searchStrategy: String = "DEFAULT",
        @Query("isTyPlusIncluded") isTyPlusIncluded: Boolean = false,
        @Query("storefrontId") storefrontId: String = "1",
        @Query("countryCode") countryCode: String = "TR",
        @Query("language") language: String = "tr",
        @Query("channelId") channelId: String = "1",
        @Query("tag") tag: String? = null,
    ): SearchResponse
}
```

```kotlin
class TrendyolHeadersInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("Accept", "*/*")
            .header("Accept-Language", "tr-TR,tr;q=0.9")
            .header("Origin", "https://www.trendyol.com")
            .header("Referer", "https://www.trendyol.com/")
            .header("x-web-req-host", "www.trendyol.com")
            .build()
        return chain.proceed(request)
    }
}

val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
```

> API çok fazla ek alan döndürüyor; `ignoreUnknownKeys = true` zorunlu.

## 5. Veri katmanı (Room)

```kotlin
@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val contentId: Long,
    val name: String,
    val brand: String,
    val category: String,
    val url: String,
)

@Entity(
    tableName = "price_snapshots",
    primaryKeys = ["contentId", "capturedAt"],
)
data class PriceSnapshotEntity(
    val contentId: Long,
    val capturedAt: Long,
    val price: Double,
    val oldPrice: Double?,
    val discountPct: Double?,
    val lowestWindow: Int?,
    val signals: String,
    val rating: Double?,
    val ratingCount: Int,
    val verified: Boolean,
)

@Entity(tableName = "watched")
data class WatchedEntity(
    @PrimaryKey val contentId: Long,
    val createdAt: Long,
    val lastNotifiedPrice: Double?,
)

@Entity(tableName = "notified")
data class NotifiedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contentId: Long,
    val price: Double,
    val notifiedAt: Long,
)
```

- `price_snapshots` ürün başına her taramada bir satır; eski satırlar 90 günden sonra temizlenebilir.
- `watched` kullanıcının takip listesi; `notified` aynı fiyat için tekrar bildirimi engeller.

## 6. Kural motoru (`DealJudge`)

```kotlin
enum class DealVerdict { VERIFIED, UNVERIFIED, NOT_A_DEAL }

object DealJudge {
    private val trustTags = setOf(
        "Geçen Yıldan Düşük Fiyatlar",
        "Bugün Fiyatı Düşenler",
        "Süper Fırsat Ürünü",
        "Büyük Fırsat Ürünü",
    )
    private val lowestRegex = Regex("""Son (\d+) Günün En Düşük Fiyatı""")

    fun evaluate(p: ProductDto, minDiscount: Double = 10.0): DealVerdict {
        val price = p.price.sanitizedPrice ?: return DealVerdict.NOT_A_DEAL
        val final = price.finalPrice?.value ?: return DealVerdict.NOT_A_DEAL
        val old = price.strikeThroughPrice?.value ?: return DealVerdict.NOT_A_DEAL
        if (old <= final) return DealVerdict.NOT_A_DEAL
        val discount = (old - final) / old * 100
        if (discount < minDiscount) return DealVerdict.NOT_A_DEAL

        val tags = p.tagDetails.mapNotNull { it.displayName }
        val trusted = tags.any { it in trustTags || lowestRegex.containsMatchIn(it) } ||
            p.labels?.dealBadge != null
        return if (trusted) DealVerdict.VERIFIED else DealVerdict.UNVERIFIED
    }
}
```

Ek kurallar (önerilen):

- `VERIFIED` + `rating >= 4.0 && ratingCount >= 10` → ana fırsat listesi.
- `UNVERIFIED` → "şüpheli" sekmesi, bilgi notuyla gösterilir.
- Yeni düşüş: `previousPrice > currentPrice` (Room'daki son snapshot'tan).
- Bildirim tetikleyicisi: `VERIFIED` veya takip edilen ürünün fiyatı düştü.

## 7. Arka plan taraması (WorkManager)

```kotlin
class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        // 1) ayarlardaki kategorileri gez (sayfa başına 1-2 sayfa)
        // 2) DealJudge.evaluate + Room upsert
        // 3) yeni düşüş / doğrulanmış fırsat → bildirim
        return Result.success()
    }
}

fun scheduleScan(context: Context) {
    val request = PeriodicWorkRequestBuilder<ScanWorker>(30, TimeUnit.MINUTES)
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        )
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "deal-scan",
        ExistingPeriodicWorkPolicy.KEEP,
        request,
    )
}
```

- WorkManager minimum aralığı 15 dakikadır; 30 dk hem rate-limit hem pil için iyidir.
- İstekler arası `delay(1500)` koy; kategori sayfası 1-2'yi geçmesin.
- Android 13+ için `POST_NOTIFICATIONS` iznini ilk açılışta iste.

## 8. Ekranlar (Material 3)

| Ekran | İçerik | M3 bileşenleri |
| --- | --- | --- |
| **Fırsatlar** (ana sekme) | Doğrulanmış fırsat akışı; kategori çipleri, sıralama | `TopAppBar`, `LazyColumn`, `ElevatedCard`, `FilterChip`, `AssistChip`, `Badge` |
| **Ürün Detayı** | Görsel, fiyat/eski fiyat, indirim yüzdesi, etiketler, puan, fiyat geçmişi grafiği, "Takip et" | `TopAppBar` (geri), `AsyncImage`, `Card`, `LinearProgressIndicator`, `Button`/`FilledTonalButton` |
| **Takip** | Takip edilen ürünler ve son bildirimler | `LazyColumn`, `ListItem`, `SwipeToDismissBox` (kaldır) |
| **Ayarlar** | Min indirim eşiği, kategoriler, bildirim aç/kapa, tarama sıklığı | `ListItem`, `Slider`, `Switch`, `RadioButton` |

- Alt navigasyon: `NavigationBar` ile 3 sekme (Fırsatlar, Takip, Ayarlar).
- Tema: `MaterialTheme(colorScheme = if (dynamic) dynamicLightColorScheme(ctx) else LightColors)`; koyu tema desteği.
- `enableEdgeToEdge()` + `Scaffold` ile sistem çubukları.

## 9. Sıfır maliyetli çalışma modeli

1. **Cihaz içi (öncelikli):** Uygulama WorkManager ile kendi taramasını yapar; veri Room'da.
   Sunucu yok, hesap yok, ücret yok.
2. **Opsiyonel paylaşımlı akış:** `trendyol-api/discount_report.py` periyodik çalışıp
   `deals.json` üretir; bu dosya GitHub Pages'te statik yayınlanır. Uygulama bu JSON'u
   okuyarak sunucu taramasının sonucunu da gösterir (ücretsiz barındırma).
   - JSON sözleşmesi: `content_id, name, brand, category, url, price, old_price,
     discount_pct, lowest_window, trust_signals, rating, rating_count, merchant_id,
     sponsored, query, verified`.

## 10. Yol haritası

| Faz | İş | Çıktı |
| --- | --- | --- |
| 0 | API keşfi ve doğrulama | tamam — `trendyol-api/` |
| 1 | Compose iskeleti: Navigation + tema + Fırsatlar ekranı (canlı API) | çalışan ilk ekran |
| 2 | Room + çevrimdışı önbellek + filtreler | kalıcı veri |
| 3 | `DealJudge` + `ScanWorker` + bildirim | otomatik fırsat yakalama |
| 4 | Fiyat geçmişi grafiği, takip listesi, ayarlar | tam ürün |
| 5 (ops.) | GitHub Actions → `deals.json` → GitHub Pages akışı | cihaz dışı tarama |

## 11. Riskler ve dikkat

- Trendyol sık isteğe 429/koruma uyguluyor: sayfa sayısını sınırla, istek aralarını koru.
- API resmî değil; alan adları/uçlar değişebilir — DTO'ları `ignoreUnknownKeys` ile savunmacı yaz.
- Uygulama yalnızca herkese açık ürün/fiyat verisini okumalı; KVKK ve kullanım şartlarına uy.
- Arka plan taraması pil/veri kullanır; kullanıcı ayarlarından kapatılabilir olmalı.
