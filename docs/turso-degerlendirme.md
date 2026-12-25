# Turso'ya taşımak mantıklı mı? — Değerlendirme

Turso: barındırılan libSQL (SQLite uyumlu) veritabanı. Ekim 2026'da Supabase
tarafından satın alındı; ücretsiz plan aynı kaldı.

## Ücretsiz plan sınırları (Aralık 2026)

| Limit | Free |
| --- | --- |
| Veritabanı | 100 |
| Depolama | 5 GB |
| Aylık okunan satır | 500 milyon |
| Aylık yazılan satır | 10 milyon |
| Aylık sync | 3 GB |
| Point-in-time restore | 1 gün |
| Kredi kartı | gerekmez |

Limitlerden biri aşılırsa Free plan **tamamen bloke (BLOCKED)** olur; aşım için
ücret ödenmez, upgrade istenir.

## Bizim gerçek kullanım tahminimiz

- Tarama: 30 dakikada 1 → günde 48 run.
- Run başına ~100 ürün upsert'i + sadece fiyat/etiket değişenler için 1 geçmiş satırı.
- Yazma: ~5.000 satır/gün ≈ 150.000 satır/ay → limitin %1,5'i.
- Depolama: 5 yıl sonra bile birkaç on MB → 5 GB'ın çok altı.
- Okuma: uygulama yalnızca GitHub Pages'teki `latest.json`'u okuyorsa Turso okuma
  neredeyse sıfır; analiz sorguları günde birkaç bin satır.

Sonuç: kota açısından fazlasıyla rahat.

## Artılar

- Gerçek SQL: `GROUP BY`, `JOIN`, indeks, `price_history` üzerinden analiz sorguları
  (aylık indirim ortalaması, ürün bazlı en düşük fiyat, indirim dönemi süresi) JSON'la
  uğraşmadan yazılabilir.
- Repo temiz kalır: `state.json` 200 KB'dan büyümeye başlamıştı; her run commit edilen
  geçmiş dosyası repo geçmişini şişirir. Turso'da bu yük yok.
- Çok yazarlı/transactional: ileride admin paneli, ikinci bir worker, mobil uygulama
  senkronizasyonu eklenirse çakışma olmadan çalışır.
- SQLite uyumlu: yerelde aynı şemayla geliştirip (tek dosya `.db`) prod'da Turso'ya
  bağlanmak kolay; migration maliyeti düşük.
- 1 günlük point-in-time restore ve veritabanı dallandırma.
- SDK ve HTTP API: GitHub Actions, Python, JS; istek başı HTTP çağrısı.
- Gömülü replika: sunucuya yakın bir SQLite kopyası ile okuma gecikmesi düşer.
- Supabase çatısı: uzun vadede Postgres/ekosistem ile entegrasyon ihtimali.

## Eksiler

- Fazladan hesap + API token yönetimi: token GitHub Secrets'ta durur, sızarsa
  veritabanı tamamen açılır (Actions'ta `TURSO_DATABASE_URL`, `TURSO_AUTH_TOKEN`).
- Mobil uygulama Turso'ya doğrudan bağlanmamalı: istemciye gömülen token gizli olamaz.
  Bu yüzden uygulama yine GitHub Pages'teki statik `latest.json`'u okumak zorunda;
  Turso sadece arka planda analiz deposu olur (build tarafında token).
- Yeni kırılganlık noktası: Actions içinde ağ hatası, Turso kesintisi, kota blokesi →
  feed üretimi etkilenmesin diye yazma kısmı hata toleranslı kurulmalı.
- Satır maliyetlendirmesi sezgisel değil: indekssiz sorgu tüm tabloyu tarar ve okuma
  sayacını uçurur; şemayı indekslerle doğru kurmak gerekir.
- Vendor riski: Turso'nun sahibi değişti (Supabase); plan/limitler ileride değişebilir.
- Şu anki ihtiyaç için fazla: 100 satırlık JSON ile aynı soruları zaten sorabiliyoruz
  (`analysis` bloğu, `stats.json`, `history/<id>.json`).
- Kopya veri: GitHub Pages feed'i zaten veri içeriyor; Turso ile iki yerde veri tutulur
  (kabul edilebilir: biri yayın, biri arşiv).

## Karar

**Şimdi taşımak zorunlu değil; mantıklı ama ancak şu durumda:**

- takip edilen ürün sayısı binleri geçince / ayların geçmişi birikince JSON
  `state.json` (şu an 200 KB) yazma ve okuma için ağırlaşınca,
- ürün bazlı analizleri sık sık sorgulamak gerektiğinde (raporlar, dashboard),
- birden fazla yazar (ör. hem Actions hem yerel tarayıcı) aynı veriyi güncellemeye
  başladığında.

**Önerilen geçiş yolu (hazırlık, büyük iş değil):**

1. `finder/storage.py` arkasına bir arayüz koy: `load_state()`, `save_state()`,
   `write_history()` — şu an JSON uygulaması, sonra Turso uygulaması.
2. GitHub Actions'a `TURSO_DATABASE_URL` / `TURSO_AUTH_TOKEN` secret'larını ekle,
   şemayı `migrations/001_init.sql` ile kur (products, price_history, deal_episodes).
3. Yayın tarafı değişmez: `feed/latest.json` yine GitHub Pages'te kalır; uygulama
   etkilenmez.
4. Kota izleme: Turso panelindeki satır okuma/yazma sayacına bak; `BLOCKED` geldiğinde
   `storage.py` JSON'a düşer.

**Alternatif:** Aynı ihtiyaç için Supabase Postgres (500 MB) ya da Neon; Turso'nun artısı
SQLite dosyası ile yerel geliştirme kolaylığı ve düşük gecikmeli replika. Şimdilik en
sağlıklısı: JSON niyetli kal, Tetikleyici geldiğinde `storage.py` üzerinden Turso'ya geç.
