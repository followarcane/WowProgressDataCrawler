# WowProgressDataCrawler

[Azerite.app](https://azerite.app) için LFG (looking-for-guild) veri servisi.

WoWProgress + Raider.IO LFG listelerini birleştirir, Raider.IO/WarcraftLogs ile zenginleştirir, PostgreSQL’de tutar. Discord bot bu veriyi `GET /api/v1/wdc/latest-lfg` ile çeker.

Yol haritası: [ROADMAP.md](./ROADMAP.md) · Deploy: [DEPLOY.md](./DEPLOY.md) (Docker + GHCR)

---

## Rol (ekosistem)

```
WowProgress + Raider.IO ──► DataCrawler (:8080, DB: wowdatacrawler)
                                      │
                                      │  GET /api/v1/wdc/latest-lfg  (HTTP Basic)
                                      ▼
                             Discord Bot (:1905) ──► Discord kanalları
                                      │
                                      ▼
                               Frontend (azerite.app)
```

Ortak PostgreSQL yok; sözleşme = HTTP JSON + Basic auth.

| Repo | Rol |
|------|-----|
| **Bu repo** | Scrape + enrich + LFG API |
| [wow-lfg-discord-bot](https://github.com/followarcane/wow-lfg-discord-bot) | Poll → filtre → Discord embed |
| [wow-discord-bot-frontend](https://github.com/followarcane/wow-discord-bot-frontend) | Dashboard |

---

## Stack

- Java 17
- Spring Boot 2.6.4 (Gradle)
- Spring Data JPA + PostgreSQL
- Spring Security (HTTP Basic)
- Jsoup (WoWProgress HTML)
- Raider.IO Character Profile API (enrich)
- WarcraftLogs API (enrich)

---

## Ne yapıyor?

1. **~5 dakikada bir** WoWProgress LFG scrape + Raider.IO recruitment JSON (`recent`/`featured`) çeker.
2. `region+realm+name` ile dedupe; bir kaynak fail olursa diğerinin DB satırları korunur.
3. Liste değiştiyse enrich + `replaceAll`; her karakter için:
   - Raider.IO profil / raid progression
   - WarcraftLogs ranking
   - WoWProgress karakter sayfasından commentary + languages (WP kaynaklıysa)
4. **`GET /api/v1/wdc/latest-lfg`** — JSON (additive: `source`, `sources[]`, `wowProgressUrl`, `raiderIoUrl`).

Flag: `WDC_LFG_RAIDERIO_ENABLED` / `lfg.sources.raiderio.enabled`.

---

## API

### `GET /api/v1/wdc/latest-lfg`

- **Auth:** HTTP Basic (`ROLE_USER` veya `ROLE_ADMIN`)
- **Port:** `8080`

```bash
curl -u 'USER:PASSWORD' http://127.0.0.1:8080/api/v1/wdc/latest-lfg
```

Örnek alanlar (özet): `name`, `guild`, `region`, `realm`, `iLevel`, `commentary`, `languages`, `source`, `sources`, `wowProgressUrl`, `raiderIoUrl`, `raiderIOData`, `raidProgressions`, `warcraftLogsData`, `bossRanks`.

Admin user endpoint’leri (`/api/v1/user/**`) ayrıca `ROLE_ADMIN` ister.

---

## Lokal çalıştırma

### 1. Postgres

```bash
cd docker && docker compose up -d
```

Compose varsayılanı: DB `wowdatacrawler`, user `postgres`, password `pass`, port `5432`.

### 2. Config (env first)

```bash
cp .env.example .env
# WCL / Discord / Basic değerlerini doldur
set -a && source .env && set +a
```

Alternatif: `application-local.yml.example` → `src/main/resources/application-local.yml` (gitignore’lu), sonra:

```bash
./gradlew bootRun --args='--spring.profiles.active=local'
```

| Env | Açıklama |
|-----|----------|
| `WDC_DB_*` | JDBC |
| `WDC_BASIC_USER` / `WDC_BASIC_PASSWORD` | API Basic (bot ile aynı); boş DB’de seeder bunlardan admin oluşturur |
| `WDC_WCL_CLIENT_ID` / `WDC_WCL_CLIENT_SECRET` | WarcraftLogs |
| `WDC_RAIDERIO_URL` | Profile enrich base |
| `WDC_DISCORD_WEBHOOK_URL` / `WDC_DISCORD_HEALTH_CHECK_URL` | Alert (opsiyonel) |
| `WDC_VERSION_FILE` | Varsayılan `./version.txt` |

Local örnek Basic: `.env.example` içinde `pyro`/`pyro` — **prod’da kullanma**.

### 3. Çalıştır

```bash
./gradlew bootRun
```

JAR:

```bash
./gradlew clean bootJar
java -jar build/libs/WowProgressDataCrawler-0.0.1-SNAPSHOT.jar
```

---

## Proje yapısı (özet)

```
api/v1/controller/     → WowDataCrawlerController, AdminController
domain/model/          → CharacterInfo, RaiderIOData, WarcraftLogsData, …
infrastructure/service → WowDataCrawlerService, RaiderIOService, WarcraftLogsService
security/              → Basic auth
docker/                → Postgres compose
```

---

## Güvenlik notları

- LFG API Basic auth ile korunur; crawler prod’da **dışarı açılmamalı** (`127.0.0.1:8080`).
- Secret’lar `.env` / GitHub Secrets — JAR içine gömme.
- Prod: `main` → GHCR image → `docker compose up -d` — [DEPLOY.md](./DEPLOY.md).

---

## Lisans

[LICENSE](./LICENSE)
