# Neon kurulumu (Postgres)

Hedef: her taramadan sonra ürünleri, fiyat geçmişini ve indirim dönemlerini
Neon'daki Postgres veritabanına yazmak. JSON feed'i (GitHub Pages) aynen kalır;
Neon ek bir analiz deposudur. Bağlantı dizesi tanımlı değilse tarama yine sorunsuz
çalışır, sadece Neon adımı atlanır.

## 1. Neon projesi oluştur

1. https://console.neon.tech → GitHub hesabıyla giriş yap (kredi kartı gerekmez).
2. **New Project**: ad `finderapi`, bölge olarak size yakın olanı seç (ör. AWS
   Europe Frankfurt), Postgres sürümü varsayılan.
3. Proje açılınca **Connect** → **Connection string** bölümünden dizeyi kopyala:
   ```
   postgresql://<user>:<password>@<endpoint>.neon.tech/<db>?sslmode=require
   ```
   Havuzlanmış (pooled, port 6543) veya doğrudan (direct, 5432) başlık fark etmez;
   kısa ömürlü bağlantılarımız için ikisi de çalışır.

> Bu dize bir sırdır. Repoya, ekran görüntüsüne, sohbete koymayın.

## 2. GitHub secret'ı ekle

Depo → **Settings → Secrets and variables → Actions → New repository secret**

- Name: `NEON_DATABASE_URL`
- Value: kopyaladığın bağlantı dizesi

Workflow bu secret'ı iki adımda kullanır: `python -m finder.migrate` (şemayı kurar)
ve `python -m finder --out feed` (tarama + Neon senkronizasyonu).

## 3. İlk çalıştırma

1. **Actions → Scan marketplace deals → Run workflow**.
2. Log'da sırasıyla şunları görmelisin:
   ```
   [migrate] 001_init.sql uygulandı
   [trendyol] taraniyor ...
   [hepsiburada] taraniyor ...
   [neon] 98 urun, 183 gecmis, 48 donem senkronize edildi
   ```
3. Neon → **SQL Editor**'de doğrula:
   ```sql
   SELECT source, count(*) AS urun FROM products GROUP BY source;
   SELECT count(*) AS gecmis_satiri FROM price_history;
   SELECT count(*) AS donem FROM deal_episodes;
   SELECT generated_at, deal_count, verified_count FROM scan_runs ORDER BY generated_at DESC LIMIT 5;
   ```

## 4. Yerel çalıştırma (isteğe bağlı)

PowerShell:
```powershell
$env:NEON_DATABASE_URL = "postgresql://..."
python -m finder.migrate
python -m finder -q laptop --out feed
```

Git Bash:
```bash
export NEON_DATABASE_URL="postgresql://..."
python -m finder.migrate
```

## Şema (`migrations/001_init.sql`)

| Tablo | İçerik |
| --- | --- |
| `products` | Kaynak + ürün kimliği başlığında güncel ad, marka, kategori, URL, fiyatlar, puan, görseller, açıklama |
| `price_history` | Her fiyat/etiket değişimi: `(source, product_id, observed_at)` tekil, `price`, `old_price`, `discount_pct`, `verified`, `trust_signals` |
| `deal_episodes` | Doğrulanmış indirim dönemleri: `started_at`, `ended_at`, `max_discount_pct`, `last_seen_at` |
| `scan_runs` | Her taramanın özeti: kaynaklar, deal/verified sayıları, ortalama indirim, fiyat düşüşü sayısı |
| `product_stats` (view) | Ürün başına gözlem sayısı, geçmişin min/ortalama fiyatı, maksimum indirim |

Yazma biçimi: upsert (`ON CONFLICT ... DO UPDATE`) — aynı run tekrar çalıştırılırsa
veri çoğalmaz.

## Örnek analiz sorguları

```sql
-- En yüksek ortalama indirimi gören ürünler
SELECT p.source, p.name, p.brand, round(avg(e.max_discount_pct), 1) AS ort_indirim
FROM deal_episodes e
JOIN products p USING (source, product_id)
GROUP BY p.source, p.product_id, p.name, p.brand
ORDER BY ort_indirim DESC
LIMIT 20;

-- Bir ürünün fiyat geçmişi
SELECT observed_at, price, old_price, discount_pct, verified
FROM price_history
WHERE source = 'trendyol' AND product_id = '1180513610'
ORDER BY observed_at;

-- Sona eren indirimler / süreleri
SELECT source, product_id, started_at, ended_at,
       round(extract(epoch FROM (ended_at - started_at)) / 86400, 1) AS gun
FROM deal_episodes
WHERE ended_at IS NOT NULL
ORDER BY ended_at DESC
LIMIT 20;

-- Günlük tarama trendi
SELECT date_trunc('day', generated_at) AS gun, sum(deal_count) AS firsat, sum(verified_count) AS dogrulanmis
FROM scan_runs
GROUP BY 1
ORDER BY 1 DESC;
```

## Davranış ve hata toleransı

- `NEON_DATABASE_URL` yoksa: `finder.migrate` "atlandı" der; `sync_neon` sessizce
  döner. JSON çıktıları her durumda yazılır.
- DB'ye ulaşılamazsa ya da sorgu hata verirse: `[uyari] Neon senkronizasyonu basarisiz: ...`
  yazılır, tarama başarılı sayılır (workflow kırılmaz).
- `psycopg` kurulu değilse: aynı uyarı verilir, JSON akışı devam eder.
- Kota aşımı (ücretsiz plan: 100 CU-saat/ay, 1 GB/proje, 5 GB egress/ay) durumunda
  Neon compute'u ay sonuna kadar askıya alır; bu sırada senkronizasyon uyarı verip
  atlar, tarama devam eder.
