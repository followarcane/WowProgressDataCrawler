# WowProgressDataCrawler — Yol Haritası

> **Bu dosya sadece bu repo için.**  
> Discord bot (`wow-lfg-discord-bot`) ve frontend (`wow-discord-bot-frontend`) **ayrı repolar** — onların işleri burada yok.  
> Bot bu servisi sadece HTTP ile kullanır: `GET /api/v1/wdc/latest-lfg` (Basic auth).

---

## Ne işe yarıyor?

```
WoWProgress scrape (+ RIO/WCL enrich) → Postgres → :8080 /api/v1/wdc/latest-lfg
                                                      ↑
                                         Discord bot (başka repo) poll eder
```

Prod: Docker (`wowdatacrawler` container) · `127.0.0.1:8080` · host Postgres.

---

## Durum (22 Temmuz 2026) — özet

| Alan | Durum |
|------|--------|
| Secrets → env (`WDC_*`) | Done |
| GitHub Secrets | Done |
| Docker + GHCR + Actions deploy | Done (repo + sunucu container ayakta) |
| Eski systemd/JAR | Kapalı |
| LFG kaynağı | Hâlâ **sadece WoWProgress** |
| Raider.IO | Sadece karakter **enrich** — LFG listesi değil |

**Altyapı / deploy bu repo için bitti.** Kalanlar ürün + temizlik.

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

Bugün guild’ler LFG’yi yalnız WoWProgress’ten alıyor. Amaç: Raider.IO LFG’yi de crawl edip **tek API**’de birleştirmek.

```
WowProgressFetcher ──┐
                     ├──► Normalize → Dedupe → Persist → latest-lfg
RaiderIoLfgFetcher ──┘
```

**E0 — Keşif (koddan önce)**

- [ ] Raider.IO’da LFG / looking-for-guild yüzeyi nedir? (HTML, API, RSS?)
- [ ] Rate limit + ToS notu
- [ ] WoWProgress ile ortak alan map’i
- [ ] Karar: scrape / resmi API / hibrit

**E1 — Mimari**

- [ ] `LfgSource`: `WOWPROGRESS`, `RAIDERIO`
- [ ] Ortak model + `source` / `sources[]`
- [ ] Mevcut scrape → `WowProgressLfgFetcher`
- [ ] Yeni `RaiderIoLfgFetcher`
- [ ] Kaynak başına bağımsız schedule
- [ ] **Source-aware upsert** (bir kaynak fail → diğerini `deleteAll` ile silme)
- [ ] Dedupe: `region+realm+name`
- [ ] Flag: `lfg.sources.raiderio.enabled`

**E2 — API (bot kırılmasın — additive)**

- [x] `source` alanı (`WOWPROGRESS` | `RAIDERIO`) — entity + `latest-lfg` response
- [ ] `sources[]`, `raiderIoUrl`, `wowProgressUrl` (multi-source gelince)
- [x] Eski alanlar aynen kaldı

**E3 — Operasyon**

- [ ] Kaynak fail → diğer akış devam
- [ ] Alert: kaynak X saattir 0 kayıt

**Başarı:** İki kaynaktan LFG; duplicate yok; bir kaynak down iken diğeri ayakta.  
*(Embed’de “Source: …” göstermek Discord bot reposunun işi — burada sadece API alanı.)*

### 4. Faz F — Opsiyonel (bu repo)

- [ ] Crawl metrik logları (`[LFG_CRAWL] source=…`) — kısmen: `[LFG_CRAWL]` eklendi
- [x] Basit health/status endpoint (`GET /health`)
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
| `WowDataCrawlerService.java` | WoWProgress schedule/scrape |
| `RaiderIOService.java` | Profile enrich (LFG listesi değil) |
| `WowDataCrawlerController.java` | `latest-lfg` |
| `Dockerfile` / `docker-compose.yml` | Prod runtime |
| `.github/workflows/deploy.yml` | CI/CD |

---

*Son güncelleme: 22 Temmuz 2026 — altyapı bitti; kalan odak Faz E (Raider.IO LFG).*
