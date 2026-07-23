# CI/CD — Docker + GHCR

`main` push → image build → `ghcr.io/followarcane/wowprogressdatacrawler` → VPS’te
`docker compose pull && up -d`.

Manuel JAR / `systemctl start wowdatacrawler` **kalkıyor**. Host Postgres **aynı kalır**.

```
git push origin main
       ↓
GitHub Actions
  1. docker build + push (GHCR)  tags: latest + <sha>
  2. SCP docker-compose.yml + scripts/deploy.sh
  3. SSH: .env yaz → compose pull/up → healthcheck
       ↓
container: wowdatacrawler  →  127.0.0.1:8080
       ↓
wowdiscordbot (systemd) poll latest-lfg
```

---

## 1. Sunucu — bir kerelik

```bash
# Docker yoksa
curl -fsSL https://get.docker.com | sh
systemctl enable --now docker

mkdir -p /root/projects/wowdatacrawler

# Eski JAR servisini kapat (ilk Docker deploy de otomatik dener)
systemctl stop wowdatacrawler.service
systemctl disable wowdatacrawler.service
```

Postgres host’ta kalsın (`pyro` @ mevcut DB). Container JDBC için `.env` içindeki
`WDC_DB_URL` (prod JAR’daki gibi `198.7.127.244` veya `host.docker.internal`) çalışır.

Port: yalnız `127.0.0.1:8080` — dışarı açma.

### Schema / Flyway

`ddl-auto: validate` + **Flyway açık**. `src/main/resources/db/migration/V*.sql`
container start’ta uygulanır. Yeni kolon = yeni `V6__….sql` commit et; **elle ALTER yok**.

Mevcut prod DB (history yok): ilk açılışta `baseline-on-migrate` V1’i baseline alır,
sonra pending V2+ çalışır (`IF NOT EXISTS` güvenli).

Opsiyonel: `WDC_FLYWAY_ENABLED=false` (acil rollback; önerilmez).


---

## 2. GitHub Secrets

| Secret | Zorunlu | Açıklama |
|--------|---------|----------|
| `VPS_HOST` | Evet | VPS IP |
| `VPS_SSH_KEY` | Evet | Deploy private key |
| `WDC_DB_URL` | Evet | Prod JDBC (JAR’dan) |
| `WDC_DB_USER` | Evet | `pyro` |
| `WDC_DB_PASSWORD` | Evet | Prod DB pass |
| `WDC_BASIC_USER` | Evet | Bot ile aynı |
| `WDC_BASIC_PASSWORD` | Evet | Bot ile aynı |
| `WDC_WCL_CLIENT_ID` | Önerilir | WCL |
| `WDC_WCL_CLIENT_SECRET` | Önerilir | WCL |
| `WDC_DISCORD_WEBHOOK_URL` | Hayır | Version alert |
| `WDC_DISCORD_HEALTH_CHECK_URL` | Hayır | Crawl health |
| `WDC_GOOGLE_API_KEY` | Hayır | |
| `GHCR_TOKEN` | Private image ise | PAT `read:packages` |
| `GHCR_USER` | Private ise | genelde `followarcane` |

Push için Actions `GITHUB_TOKEN` yeter. Repo/package **private** ise sunucuda pull için
`GHCR_TOKEN` şart. Package’ı public yaparsan token opsiyonel.

Opsiyonel: Environment `production`.

Lokal `.env` (gitignore) → GitHub Secrets’a kopyala; değerler prod JAR’dan geldi.

---

## 3. İlk deploy

```bash
git push origin main
# veya Actions → Run workflow
```

Kontrol:

```bash
ssh root@VPS_IP
cd /root/projects/wowdatacrawler
docker compose ps
docker compose logs -f --tail=100
curl -s -u "$WDC_BASIC_USER:$WDC_BASIC_PASSWORD" http://127.0.0.1:8080/api/v1/wdc/latest-lfg | head
```

---

## 4. Günlük komutlar

```bash
cd /root/projects/wowdatacrawler
docker compose ps
docker compose logs -f app
docker compose restart
docker compose pull && docker compose up -d
```

Eski trio (dashboard/bot hâlâ systemd):

```bash
systemctl status azeritedashboard.service
systemctl status wowdiscordbot.service
docker compose -f /root/projects/wowdatacrawler/docker-compose.yml ps
```

---

## 5. Rollback

```bash
cd /root/projects/wowdatacrawler
# önceki sha
export WDC_IMAGE=ghcr.io/followarcane/wowprogressdatacrawler:<eski-sha>
# .env içinde WDC_IMAGE satırını güncelle veya:
WDC_IMAGE=ghcr.io/followarcane/wowprogressdatacrawler:<eski-sha> docker compose up -d
```

---

## 6. Sorun giderme

| Sorun | Çözüm |
|-------|--------|
| `denied` GHCR pull | `GHCR_TOKEN` + package visibility |
| DB connection refused | `WDC_DB_URL` / Postgres `listen_addresses` / firewall |
| Bot LFG yok | `127.0.0.1:8080` publish? Basic aynı mı? |
| Eski JAR hâlâ ayakta | `systemctl disable --now wowdatacrawler` |
| Healthcheck fail | `docker compose logs` |

---

## Lokal

```bash
# sadece Postgres
cd docker && docker compose up -d

# app (image build)
docker compose up -d --build   # root compose image pull bekler; local build:
docker build -t wowdatacrawler:local .
WDC_IMAGE=wowdatacrawler:local docker compose up -d
```
