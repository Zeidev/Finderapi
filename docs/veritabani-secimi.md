# Ücretsiz Veritabanı Seçimi (Aralık 2026)

Kriter: 7 günlük (veya benzeri) hareketsizlikte kapanmamak, cömert limitler,
sorunsuz çalışma. Değerlendirilen servislerin güncel maddeleri:

| Servis | Hareketsizlik | Depolama | Okuma/Yazma | Kart | Not |
| --- | --- | --- | --- | --- | --- |
| **Neon** (Postgres) | **Proje kapanmaz**; boşta kalan compute 5 dk sonra uyur, ilk sorguda ~0,5 sn'de uyanır | 1 GB/proje, 20 GB hesap | 100 CU-saat/proje/ay, 5 GB egress/ay | istemiyor | 100 proje, 10 branch, PITR (6 saat) |
| **Turso** (libSQL/SQLite) | Hareketsizlik kuralı yok; "boşta sadece depolama" | 5 GB | 500M satır okuma/ay, 10M satır yazma/ay | istemiyor | Limit aşımında Free plan bloke olur (BLOCKED) |
| **Cloudflare D1** (SQLite) | Duraklatma yok | 5 GB hesap (500 MB/DB) | 5M okuma/gün, 100K yazma/gün | istemiyor | 10 DB, Time Travel 7 gün; erişim Cloudflare API/Worker |
| **Supabase** (Postgres) | ⚠️ 7 gün hareketsizlikte proje duraklatılır | 500 MB | 2 proje | istemiyor | Duraklatma sonrası panelden geri açılır |
| **MongoDB Atlas M0** | ⚠️ 30 gün bağlantısız kalırsa duraklatılır | 512 MB | 100 op/sn | istemiyor | NoSQL |

## Karar: **Neon (Postgres)**

**Neden:**
- Hareketsizlikte proje duraklatma yok (resmî FAQ: "Neon doesn't pause projects for
  inactivity on any plan, including Free"). Compute'un uyuması bir kapanma değil;
  ilk bağlantı onu uyandırır.
- Bizim kullanımımız için limitler çok geniş: ayda ~150 bin upsert, birkaç GB'lık
  olmayan veri, çok küçük egress. 100 CU-saat/proje/ay bizim için fazlasıyla yeterli.
- Standart Postgres: her araç/kütüphane (`psycopg`, SQLAlchemy), migration, indeks,
  `pg_dump`; ileride başka bir yere taşımak kolay.
- 100 proje, 10 branch, kısa süreli geri dönüş (instant restore); GitHub Actions
  standart bağlantı dizesiyle doğrudan bağlanır, araya Cloudflare gibi ek katman
  koymak gerekmez.

**İkincil seçenek: Turso** — SQLite şemasını değiştirmeden devam etmek istersek;
5 GB depolama ve 10M yazma/ay ile en cömert ücretsiz plan; tek dikkat, limit
aşımında tamamen bloke olması (bizim kullanımımız limitlerin çok altında).

**Kaçınılacak:** Supabase Free (7 gün kuralı tam istediğin gibi kapanıyor),
MongoDB Atlas M0 (30 gün) — ikisi de uzun sessizlikte durur.

## Bizim için tahmini kullanım (Neon'da)

| Ölçü | Tahmin | Limit |
| --- | --- | --- |
| Yazma | ~150 bin satır/ay | — (CU'ya dahil) |
| Aktif compute | ~10-25 saat/ay | 100 CU-saat/ay |
| Depolama | ilk yıl < 100 MB | 1 GB |
| Egress | < 1 GB/ay | 5 GB/ay |

## Sonraki adım (uygulanırsa)

1. Neon'da proje aç, bağlantı dizesini GitHub Secrets'a koy (`NEON_DATABASE_URL`).
2. `finder/storage.py` arkasına Neon uygulaması: `products`, `price_history`,
   `deal_episodes`, `scan_runs` tabloları (`migrations/001_init.sql`).
3. Actions: tarama sonunda state'i JSON'a ek olarak Neon'a upsert eder; yayın tarafı
   değişmez (`feed/latest.json` GitHub Pages'te kalır).
4. Kota uyarısı için basit bir günlük kontrol (CU-saat kullanımı panelde görünür).
