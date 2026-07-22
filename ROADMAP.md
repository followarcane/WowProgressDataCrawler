# WowProgressDataCrawler — Yol Haritası

> **Kapsam:** Yalnızca bu repo.  
> **Üst seviye BE planı:** [BACKEND-ROADMAP](https://github.com/followarcane/wow-discord-bot-frontend/blob/main/BACKEND-ROADMAP.md) (frontend repo).  
> **Tüketici:** [wow-lfg-discord-bot](https://github.com/followarcane/wow-lfg-discord-bot) → `GET /api/v1/wdc/latest-lfg`

| | |
|--|--|
| Stack | Java 17, Spring Boot **2.6.4**, Gradle |
| Port | `8080` |
| DB | PostgreSQL `wowdatacrawler` (bot DB’sinden ayrı) |
| Auth | HTTP Basic (`ROLE_USER` / `ROLE_ADMIN`) |
| Crawl | WoWProgress LFG scrape, ~5 dk (`fixedRate = 300000`) |
| Enrich | Raider.IO **profile** API + WarcraftLogs (LFG listesi kaynağı değil) |

```
WowProgress (HTML) ──► scrape + enrich ──► DB
                                              │
                     Discord Bot ◄── GET /api/v1/wdc/latest-lfg (Basic)
```

**Kural:** Raider.IO LFG (Faz E) için A–C bitmeden yeni fetcher ekleme.

---

## Şu an (22 Temmuz 2026)

| Konu | Durum |
|------|--------|
| LFG kaynağı | Sadece WoWProgress (`WowDataCrawlerService`) |
| Raider.IO | Karakter enrich — LFG listesi değil |
| CI/CD | Yok (`.github/workflows` yok) |
| Secrets | `application.yml` / local YAML’da düz metin (DB, seed `pyro`/`pyro`) |
| Docker | Sadece local Postgres (`docker/docker-compose.yml`) |
| Persist | Değişiklikte `deleteAll` + yeniden yaz — multi-source için riskli |
| README | Eski (`mvn`); gerçek build Gradle |

---

## Sıra

```
Faz A  Git hijyeni
  ↓
Faz B  Secrets → env
  ↓
Faz C  Deploy (Actions + systemd)
  ↓
Faz E  Raider.IO LFG + dedupe + source tag   ★ ürün
  ↓
Faz F  (Opsiyonel) metrik / alert iyileştirmeleri
```

*(Faz D bot tarafında — bu repoda yok.)*

---

## Faz A — Git hijyeni

- [ ] `main` = production (deploy tetikleyecek)
- [ ] Feature branch + PR → `main`
- [ ] Stale remote branch’ler: `Warcraftlogs-Impl`, `dev` — arşivle / sil
- [x] `.gitignore`: `.env`, `*.log`, `application-local.yml`
- [ ] Commit edilmiş / geçmiş secret’ları **rotate** (DB, WCL, Discord webhook, Basic seed) — sen / ops
- [x] Bu `ROADMAP.md` + güncel `README.md`
- [ ] `DEPLOY.md` ekle (FE stilinde) — Faz C ile

**Bitti:** `main` intentional; plaintext secret yok (rotate edilmiş).

---

## Faz B — Secrets & portable config

- [x] `application.yml` → `${WDC_*}` placeholder’lar
- [x] WarcraftLogs: `${WDC_WCL_CLIENT_ID}`, `${WDC_WCL_CLIENT_SECRET}`
- [x] Raider.IO base URL: env override
- [x] Version file: `${WDC_VERSION_FILE:./version.txt}` (prod’da `/var/lib/...` ver)
- [x] Discord webhooks: env; boşsa no-op
- [x] Basic kullanıcı: `WDC_BASIC_*` ile seeder; hardcoded `pyro/pyro` kaldırıldı
- [x] `.env.example`
- [x] `application-local.yml.example`
- [ ] Secrets tablosu `DEPLOY.md`’de — Faz C

| Secret | Kullanım |
|--------|----------|
| `WDC_DB_URL` | JDBC |
| `WDC_DB_USER` / `WDC_DB_PASSWORD` | DB |
| `WDC_BASIC_USER` / `WDC_BASIC_PASSWORD` | API Basic (bot ile aynı) |
| `WDC_WCL_CLIENT_ID` / `WDC_WCL_CLIENT_SECRET` | WarcraftLogs |
| `WDC_DISCORD_WEBHOOK_*` | version / health alert |
| `WDC_GOOGLE_API_KEY` | Translate (varsa) |

**Bitti (kod):** Clone + `.env` ile ayağa kalkıyor; repo’da secret yok. Rotate hâlâ ops.

---

## Faz C — Deploy (Docker + GHCR)

- [x] `Dockerfile` (multi-stage JDK build → JRE)
- [x] `docker-compose.yml` — app only, `127.0.0.1:8080`, host Postgres
- [x] `.github/workflows/deploy.yml` — build/push GHCR + compose up
- [x] `scripts/deploy.sh` — .env + pull/up + healthcheck; eski systemd disable
- [x] `DEPLOY.md`
- [ ] Sunucu: Docker kurulumu + GitHub Secrets + ilk `main` push (ops)
- [ ] Public 8080 kapalı — compose zaten `127.0.0.1` bind

**Bitti (repo):** JAR scp / `wowdatacrawler.service` yerine container.

---

## Faz E — Multi-source LFG: Raider.IO ★

### E0. Keşif (koddan önce)

- [ ] Raider.IO LFG / looking-for-guild yüzeyi (HTML, API, RSS?)
- [ ] Rate limit + ToS notu
- [ ] Ortak alan map’i: name, realm, region, class, progress, links
- [ ] Karar: scrape / resmi API / hibrit

### E1. Mimari

Bugün: tek pipeline → değişiklikte `deleteAll` → `latest-lfg`.

Hedef:

```
WowProgressFetcher ──┐
                     ├──► Normalize → Dedupe(region+realm+name) → Persist → latest-lfg
RaiderIoLfgFetcher ──┘
```

- [ ] `LfgSource`: `WOWPROGRESS`, `RAIDERIO`
- [ ] Ortak model + `source` / `sources[]`
- [ ] Mevcut scrape’i `WowProgressLfgFetcher` olarak ayır
- [ ] `RaiderIoLfgFetcher` (yeni)
- [ ] Bağımsız schedule interval’leri
- [ ] **Source-aware upsert** — bir kaynak fail olunca diğerini silme
- [ ] Dedupe: aynı char → tek kayıt, birleşik linkler
- [ ] Flag: `lfg.sources.raiderio.enabled`

### E2. API (bot kırılmasın)

`GET /api/v1/wdc/latest-lfg` — **additive** alanlar:

```json
{
  "name": "Tyndrel",
  "realm": "Burning Legion",
  "region": "eu",
  "source": "RAIDERIO",
  "sources": ["RAIDERIO", "WOWPROGRESS"],
  "raiderIoUrl": "...",
  "wowProgressUrl": "..."
}
```

Eski alanlar aynen kalsın. Breaking → `/api/v2/wdc/...`.

### E3. Operasyon

- [ ] Kaynak fail → diğer akış devam
- [ ] Alert: kaynak X saattir 0 kayıt

**Başarı:** İki kaynaktan LFG; duplicate yok; bir kaynak down iken diğeri ayakta.

---

## Faz F — Opsiyonel (bu repo)

- [ ] Crawl / enrich metrik logları (`[LFG_CRAWL] source=... saved=...`)
- [ ] Basit health/status endpoint (Basic korumalı)
- [ ] (Sonra) Spring Boot 2.6 → 3.x — bilinçli erteleme

---

## Sözleşme — Bot ile

| | |
|--|--|
| URL | `{base}/api/v1/wdc/latest-lfg` |
| Auth | HTTP Basic |
| Crawl | ~5 dk |
| Bot poll | ~60 sn |
| Default base | `http://127.0.0.1:8080` |

---

## Sprint dilimleri (DataCrawler)

| Sprint | Süre | Çıktı |
|--------|------|--------|
| **S1** | 1–2 gün | Faz A + B |
| **S2** | 1–2 gün | Faz C |
| **S4** | 3–5 gün | Faz E |
| **S5** | 0.5 gün | Faz F / doküman polish |

---

## Bilinçli olarak sonra

- Spring Boot 3.x modernizasyon
- Paylaşılan DTO JAR (bot ile) — erken optimizasyon
- Crawler’ı dış IP’ye açmak — **yapma**

---

## Ana dosyalar

| Dosya | Rol |
|-------|-----|
| `infrastructure/service/WowDataCrawlerService.java` | WoWProgress schedule/scrape |
| `infrastructure/service/RaiderIOService.java` | Profile enrich |
| `infrastructure/service/WarcraftLogsService.java` | WCL enrich |
| `api/v1/controller/WowDataCrawlerController.java` | `latest-lfg` |
| `security/SecurityConfig.java` | Basic auth |
| `infrastructure/persistence/DatabaseSeeder.java` | Default Basic user |
| `src/main/resources/application.yml` | Config (secrets → env hedefi) |

---

*Son güncelleme: 22 Temmuz 2026 — odak: git + secrets + deploy → Raider.IO LFG multi-source*
