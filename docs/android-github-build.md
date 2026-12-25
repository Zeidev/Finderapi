# Android uygulaması — GitHub üzerinden build

`android/` klasöründe Kotlin + Jetpack Compose + Material 3 tabanlı ilk uygulama
iskeleti var. Build **GitHub Actions** üzerinde alınır (yerelde Android Studio ya da
SDK kurmak zorunda kalmadan).

## Kullanılan sürümler (Aralık 2026)

| Bileşen | Sürüm |
| --- | --- |
| Kotlin | 2.5.0 (AGP 9'un yerleşik Kotlin desteği; ayrıca `kotlin-android` uygulanmıyor) |
| Android Gradle Plugin | 9.5.3 |
| Gradle (wrapper) | 9.9.4 |
| Compose BOM | 2026.12.00 (Compose 1.13.1, Material 3 1.5.0) |
| compileSdk / targetSdk | 37 (API 37.1) / 37 |
| minSdk | 26 (Android 8.0) |
| JDK (CI) | Temurin 21 |
| Diğer | activity-compose 1.13.0, lifecycle 2.11.0, OkHttp 5.5.1, Coil 3.7.0, kotlinx.serialization 1.13.0 |

## Proje yapısı

```
android/
  settings.gradle.kts
  build.gradle.kts
  gradle.properties          # feedUrl = ... (GitHub Pages adresi)
  gradle/libs.versions.toml  # tüm sürümler tek yerde
  gradlew / gradlew.bat
  app/
    build.gradle.kts
    src/main/AndroidManifest.xml
    src/main/java/com/finderapi/app/
      MainActivity.kt
      data/FeedModels.kt      # feed JSON şeması (kotlinx.serialization)
      data/FeedRepository.kt  # OkHttp ile feed çekme
      ui/FeedViewModel.kt     # StateFlow + filtreler
      ui/FinderApp.kt         # Compose ekranları (Fırsatlar, detay, Ayarlar)
      ui/theme/Theme.kt       # Material 3 renk şeması + dynamic color
```

## GitHub Actions akışı

`.github/workflows/android-build.yml`:

1. `push` (main, `android/**` değişince) veya elle (`workflow_dispatch`) → **debug APK**
   (`./gradlew --no-daemon assembleDebug`) → artifact: `finder-debug-apk`.
2. `v*` etiketi push edilince → **release APK** (`assembleRelease`) → artifact
   `finder-release-apk` + **GitHub Release** sayfasına eklenir
   (`softprops/action-gh-release`).
3. CI'da JDK 21 (temurin) kurulur, Gradle cache `gradle/actions/setup-gradle@v4` ile
   yönetilir.

## APK'yı indirme

- **Actions** → ilgili çalıştırma → **Artifacts** → `finder-debug-apk`.
- Etiketli sürümlerde: depo ana sayfası → **Releases** → APK.
- İlk deneme için debug APK kullanılabilir (debug anahtarıyla imzalanmış, kurulabilir).

## Feed adresini değiştirme

`android/gradle.properties` içindeki `feedUrl` satırı:

```properties
feedUrl=https://<kullanici>.github.io/<repo>/latest.json
```

Build sırasında `BuildConfig.FEED_URL` olarak uygulamaya gömülür. GitHub Pages
yayınlandıktan sonra burayı kendi adresinle güncelle ve push et.

## Release imzası (ileride)

Şu an release build de debug anahtarıyla imzalanıyor (APK'nın kurulabilmesi için).
Google Play için:

```kotlin
// app/build.gradle.kts
signingConfigs {
    create("release") {
        storeFile = file(System.getenv("KEYSTORE_FILE") ?: "keystore.jks")
        storePassword = System.getenv("KEYSTORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS")
        keyPassword = System.getenv("KEY_PASSWORD")
    }
}
```

Keystore'u base64 olarak `KEYSTORE_BASE64` secret'ına koyup workflow'da decode etmek
yeterli. Bu adım henüz eklenmedi.

## Yerel doğrulama (bu makinede yapıldı)

```bash
cd android
export ANDROID_HOME="C:/Users/XPC/AppData/Local/Android/Sdk"
./gradlew --no-daemon :app:assembleDebug     # BUILD SUCCESSFUL
./gradlew --no-daemon :app:assembleRelease   # BUILD SUCCESSFUL
```

Çıktı: `android/app/build/outputs/apk/debug/app-debug.apk` (~21 MB).

## Ekranlar

- **Fırsatlar**: gradient başlık (fırsat/doğrulanmış sayaçları), arama alanı, kaynak
  çipleri (Tümü/Trendyol/Hepsiburada/Trendyolmilla), hızlı filtreler (Doğrulanmış,
  %20+, %40+), ürün kartları (görsel, marka, ad, fiyat, eski fiyat, indirim rozeti,
  takip için yer imi ikonu).
- **Ürün detayı**: alt sayfa (ModalBottomSheet) — büyük görsel, fiyatlar, etiketler,
  fiyat geçmişi grafiği (Canvas), açıklama, "Ürüne git" ve "Takip et / Takibi bırak".
- **Takip**: Room'da saklanan izleme listesi; takip edildiği fiyat vs son fiyat,
  "Fiyat düştü" rozeti, kaldırma ve ürüne gitme.
- **Ayarlar**: feed adresi, toplam/doğrulanmış sayıları, kaynak bazlı istatistik.

## Veri katmanı ve arka plan

| Parça | Görev |
| --- | --- |
| `data/local/AppDatabase.kt`, `WatchedDealEntity`, `WatchedDealDao` | Room: takip listesi (`watched_deals`) |
| `data/FeedRepository.kt` | GitHub Pages `latest.json` → `FeedDto` (OkHttp + kotlinx.serialization) |
| `work/SyncWorker.kt` | WorkManager (6 saatte bir): feed'i çeker, takip edilenlerin fiyatını günceller, fiyat düştüyse bildirim atar |
| `FinderApplication.kt` | `PeriodicWorkRequest` planı + bildirim kanalı |
| `ui/FeedViewModel.kt` | StateFlow durum, filtreler, takip ekle/çıkar |

Bildirim izni Android 13+ için uygulama ilk açılışta sorulur (`POST_NOTIFICATIONS`).
WorkManager periyodu 15 dakikadan kısa olamaz; bizde 6 saat. İnternet yokken tetiklenmez
(`NetworkType.CONNECTED`).

## Yerel doğrulama (güncel)

```
./gradlew --no-daemon :app:assembleDebug   # BUILD SUCCESSFUL (yaklaşık 2 dk, ilk seferde bağımlılık indirme)
./gradlew --no-daemon :app:assembleRelease # BUILD SUCCESSFUL
```
APK: `android/app/build/outputs/apk/debug/app-debug.apk` (~22 MB)
