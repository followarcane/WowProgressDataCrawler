# WowProgressDataCrawler — Yol Haritası

> **Bu dosya sadece bu repo için.**  
> Discord bot (`wow-lfg-discord-bot`) ve frontend (`wow-discord-bot-frontend`) **ayrı repolar** — onların işleri burada yok.  
> Bot bu servisi sadece HTTP ile kullanır: `GET /api/v1/wdc/latest-lfg` (Basic auth).

---

## Ne işe yarıyor?

```
WowProgress + Raider.IO LFG → dedupe → enrich → Postgres → :8080 /api/v1/wdc/latest-lfg
                                                                  ↑
                                                     Discord bot (başka repo) poll eder
```

Prod: Docker (`wowdatacrawler` container) · `127.0.0.1:8080` · host Postgres.

---

## Discord’a ne kim atıyor? (karıştırma)

| Mesaj | Kim | Nasıl |
|-------|-----|--------|
| `🟢 Crawl Successful` / `Total N player(s)` (**Azerite Health Check**) | **Bu repo (crawler)** | `VersionNotifierService` → `WDC_DISCORD_HEALTH_CHECK_URL` webhook |
| Karakter LFG embed (Language, iLevel, Source, …) | **wow-lfg-discord-bot** | JDA → recruitment kanalı; `latest-lfg` poll |

9 → 44 → 45 health mesajları = crawler snapshot büyüdü (RIO eklendi). Bot’u çekmemiş olman bunları etkilemez.

---

## Durum (22 Temmuz 2026) — özet

| Alan | Durum |
|------|--------|
| Secrets → env (`WDC_*`) | Done |
| GitHub Secrets | Done |
| Docker + GHCR + Actions deploy | Done (repo + sunucu container ayakta) |
| Eski systemd/JAR | Kapalı |
| Flyway | **Açık** — `db/migration/V*.sql` startup’ta; kolon ekleyince elle ALTER yok |
| LFG kaynağı | **WoWProgress + Raider.IO** (Faz E) |
| Raider.IO enrich | Karakter profil enrich (ayrı; LFG listesi değil) |

**Altyapı / deploy bu repo için bitti.** Kalanlar temizlik + ops.

> **Deploy dersi:** Flyway kapalıyken her yeni kolon (`sources`, `item_level`, `lfg_opened_at`)
> prod’da `Schema-validation: missing column` ile patladı. Artık migration commit = otomatik apply.

---

## Kalan işler (sadece bu repo)

### 1. CI doğrulama

- [x] Actions deploy yeşil (`format=long` SHA tag + VPS compose)

### 2. Hijyen / güvenlik (ops)

- [x] Stale remote branch’leri sil: `dev`, `Warcraftlogs-Impl`
- [x] `prod-from-server.jar` lokal kopyası silindi
- [x] **Rotate:** `WDC_DB_PASSWORD` + `WDC_BASIC_PASSWORD` (GitHub Secrets, sunucu `.env`, Postgres `pyro`, `users` tablosu)
- [x] Bot sync: `PROD_WOW_API_PASSWORD` + `PROD_DB_PASSWORD` (aynı `pyro` rolü) — `testdiscordbot` ayakta, LFG fetch OK
- [ ] **Manuel (panel):** WCL client secret + Discord webhook URL’lerini yenile → Secrets/`.env` güncelle  
  (3. parti panellerden; otomatik yapılamadı)
- [x] ROADMAP güncellendi

### 3. Faz E — Raider.IO LFG (asıl ürün işi) ★

```
WowProgressLfgFetcher ──┐
                        ├──► Normalize → Dedupe → Persist → latest-lfg
RaiderIoLfgFetcher ─────┘
```

**E0 — Keşif**

- [x] Yüzey: resmi `/api/v1` LFG listesi **yok**; SPA `GET /api/recruitment/recent-profiles` (+ `featured-profiles`) JSON dönüyor
- [x] Limit **5–20** (dışı 400); `entity_type=character` filtre; bölgeler `eu,us` (kr seyrek)
- [x] ToS/rate: resmi olmayan web API — kibarca delay (`lfg.delay-ms`); scraping HTML gerekmedi
- [x] Map: name/realm/region/ilvl/caption→commentary/languages; path → raiderIoUrl
- [x] Karar: **hibrit değil — JSON web API** (HTML scrape yok)

**E1 — Mimari**

- [x] `LfgSource`: `WOWPROGRESS`, `RAIDERIO`
- [x] Ortak model + `source` / `sources` (CSV entity; API’de `sources[]`)
- [x] `WowProgressLfgFetcher` + `RaiderIoLfgFetcher` + `LfgMergeService`
- [x] Tek schedule; kaynaklar bağımsız try + fail’de diğerinden silmeme (fallback)
- [x] Dedupe: `region+realm+name` (case-insensitive)
- [x] Flag: `lfg.sources.raiderio.enabled` / `WDC_LFG_RAIDERIO_ENABLED`

**E2 — API (bot kırılmasın — additive)**

- [x] `source` alanı (`WOWPROGRESS` | `RAIDERIO`)
- [x] `sources[]`, `raiderIoUrl`, `wowProgressUrl`
- [x] Eski alanlar aynen kaldı

**E3 — Operasyon**

- [x] Kaynak fail → diğer akış devam (DB fallback)
- [ ] Alert: kaynak X saattir 0 kayıt
- [x] Prod: `sources` / `item_level` / `lfg_opened_at` uygulandı (elle; Flyway kapalıydı)
- [x] **Flyway açıldı** — sonraki kolonlar `V6__….sql` ile otomatik (elle ALTER döngüsü bitti)

**Liste boyutu notu:** WP ~10 (`WDC_WOWPROGRESS_LIMIT`); RIO recent+featured × region → **~30–45 karakter normal.** Discord’a tekrar basılmama kontrolü **bot’ta** (`previousKeys` + `lastSent`) — bot `ROADMAP.md` “Liste boyutu & tekrar post”.

**Başarı:** İki kaynaktan LFG; duplicate yok; bir kaynak down iken diğeri ayakta.  
*(Embed’de “Source: …” göstermek Discord bot reposunun işi — burada sadece API alanı.)*

### 4. Faz F — Opsiyonel (bu repo)

- [x] Crawl metrik logları (`[LFG_CRAWL] source=…`)
- [x] Basit health/status endpoint (`GET /health`)
- [x] Health Discord embed: merged total + WP/RIO fetch + only/both kırılımı (`formatCrawlHealth`)
- [ ] (Sonra) Spring Boot 2.6 → 3.x

### Perf / refactor (Faz E öncesi — 22 Temmuz 2026)

- [x] Wipe-before-write kaldırıldı → enrich sonra `replaceAll` (fail’de eski DB korunur)
- [x] Snapshot değişim: tüm liste `name|realm|region` (yalnız ilk satır değil)
- [x] WCL auth fail crawl’ı öldürmez
- [x] RestTemplate connect/read timeout
- [x] RIO/WCL shared RestTemplate; WCL body log DEBUG; boss `break` → `continue`
- [x] CharacterInfo `@BatchSize` (N+1 azaltma); entity equals sadece id
- [x] Sleep: WP char 2s→500ms, RIO 300→150ms (config)
- [x] Scheduler `fixedDelay` + overlap guard
- [x] Ölü kod: TranslationService, ProxyRotator, Google Translate dep
- [x] Logging filter gürültü ↓; security DEBUG kapatıldı
- [x] Docker healthcheck → `/health` (latest-lfg hydrate yok)

### 5. Bilinçli olarak yapma / ertele

- Crawler’ı public IP’ye açmak
- Bot ile paylaşılan DTO JAR (erken)
- Discord embed / istatistik NPE — **bot reposu**

---

## Bu repoda DONE sayılanlar

- [x] `application.yml` → `${WDC_*}`
- [x] `.env.example`, local example, `.gitignore` (`.env`, jar)
- [x] `DatabaseSeeder` env-based Basic user
- [x] `Dockerfile` + `docker-compose.yml` (app only, host DB)
- [x] `.github/workflows/deploy.yml` (GHCR build/push + compose)
- [x] `scripts/deploy.sh`, `DEPLOY.md`, `README.md`
- [x] Prod: container healthy, eski systemd disabled
- [x] GitHub Secrets (`VPS_*`, `WDC_*`)

---

## Sözleşme (bot ile — değişmez kural)

| | |
|--|--|
| URL | `http://127.0.0.1:8080/api/v1/wdc/latest-lfg` |
| Auth | HTTP Basic (`WDC_BASIC_*` = bot’taki wow-api user) |
| Crawl | ~5 dk |
| Breaking change | Yasak; yeni alan additive. Major → `/api/v2/...` |

---

## Ana dosyalar

| Dosya | Rol |
|-------|-----|
| `WowDataCrawlerService.java` | Dual-source schedule / enrich / persist |
| `lfg/WowProgressLfgFetcher.java` | WoWProgress LFG scrape |
| `lfg/RaiderIoLfgFetcher.java` | Raider.IO recruitment JSON |
| `lfg/LfgMergeService.java` | Dedupe + source merge |
| `RaiderIOService.java` | Profile enrich (LFG listesi değil) |
| `WowDataCrawlerController.java` | `latest-lfg` |
| `Dockerfile` / `docker-compose.yml` | Prod runtime |
| `.github/workflows/deploy.yml` | CI/CD |

---

*Son güncelleme: 23 Temmuz 2026 — Flyway açıldı (deploy missing-column döngüsü kapandı); V*.sql startup’ta uygulanır.*
