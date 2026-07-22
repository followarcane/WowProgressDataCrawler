#!/usr/bin/env bash
# Sunucuda çalışır: .env yaz (opsiyonel) → image pull → compose up
set -euo pipefail

APP_DIR="${APP_DIR:-/root/projects/wowdatacrawler}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8080/api/v1/wdc/latest-lfg}"

cd "$APP_DIR"

echo "==> [deploy] $(date -Is) — $APP_DIR"

if [[ -n "${WDC_DB_PASSWORD:-}" ]]; then
  echo "==> [deploy] .env yazılıyor"
  umask 077
  {
    printf 'WDC_IMAGE=%s\n' "${WDC_IMAGE:-ghcr.io/followarcane/wowprogressdatacrawler:latest}"
    printf 'WDC_DB_URL=%s\n' "${WDC_DB_URL:?}"
    printf 'WDC_DB_USER=%s\n' "${WDC_DB_USER:?}"
    printf 'WDC_DB_PASSWORD=%s\n' "${WDC_DB_PASSWORD:?}"
    printf 'WDC_BASIC_USER=%s\n' "${WDC_BASIC_USER:?}"
    printf 'WDC_BASIC_PASSWORD=%s\n' "${WDC_BASIC_PASSWORD:?}"
    printf 'WDC_WCL_CLIENT_ID=%s\n' "${WDC_WCL_CLIENT_ID:-}"
    printf 'WDC_WCL_CLIENT_SECRET=%s\n' "${WDC_WCL_CLIENT_SECRET:-}"
    printf 'WDC_GOOGLE_API_KEY=%s\n' "${WDC_GOOGLE_API_KEY:-}"
    printf 'WDC_DISCORD_WEBHOOK_URL=%s\n' "${WDC_DISCORD_WEBHOOK_URL:-}"
    printf 'WDC_DISCORD_HEALTH_CHECK_URL=%s\n' "${WDC_DISCORD_HEALTH_CHECK_URL:-}"
    printf 'WDC_APP_VERSION=%s\n' "${WDC_APP_VERSION:-unknown}"
    printf 'WDC_VERSION_FILE=%s\n' "${WDC_VERSION_FILE:-/var/lib/wowdatacrawler/version.txt}"
  } > .env
  chmod 600 .env
else
  echo "==> [deploy] WDC_DB_PASSWORD yok — mevcut .env korunuyor"
  [[ -f .env ]] || { echo "ERROR: .env yok"; exit 1; }
fi

if [[ ! -f "$COMPOSE_FILE" ]]; then
  echo "ERROR: $COMPOSE_FILE yok — compose dosyasını bu dizine koy"
  exit 1
fi

# GHCR login (private package / rate limit)
if [[ -n "${GHCR_TOKEN:-}" ]]; then
  echo "==> [deploy] ghcr.io login"
  echo "$GHCR_TOKEN" | docker login ghcr.io -u "${GHCR_USER:-followarcane}" --password-stdin
fi

echo "==> [deploy] eski systemd unit varsa durdur (bir kerelik geçiş)"
if systemctl list-unit-files wowdatacrawler.service >/dev/null 2>&1; then
  systemctl stop wowdatacrawler.service 2>/dev/null || true
  systemctl disable wowdatacrawler.service 2>/dev/null || true
fi

echo "==> [deploy] docker compose pull + up"
docker compose -f "$COMPOSE_FILE" pull
docker compose -f "$COMPOSE_FILE" up -d --remove-orphans

echo "==> [deploy] healthcheck"
sleep 8
# shellcheck disable=SC1091
set -a && source .env && set +a
HTTP_CODE="$(curl -s -o /dev/null -w '%{http_code}' -u "${WDC_BASIC_USER}:${WDC_BASIC_PASSWORD}" "$HEALTH_URL" || true)"
echo "    GET ${HEALTH_URL} → ${HTTP_CODE}"
if [[ "$HTTP_CODE" != "200" ]]; then
  docker compose -f "$COMPOSE_FILE" ps
  docker compose -f "$COMPOSE_FILE" logs --tail=80
  exit 1
fi

echo "==> [deploy] tamamlandı"
docker compose -f "$COMPOSE_FILE" ps
