#!/usr/bin/env bash
# Checks that Grafana loaded the dashboard and that every panel query returns data.
# Run it after demo.sh, because some panels need traffic. Usage: ./scripts/check-monitoring.sh
set -euo pipefail
cd "$(dirname "$0")/.."

env_value() { sed -n "s/^$1=//p" .env 2>/dev/null | tr -d '\r'; }
GRAFANA_PORT="${GRAFANA_PORT:-$(env_value GRAFANA_PORT)}"
GRAFANA_URL="${GRAFANA_URL:-http://localhost:${GRAFANA_PORT:-3000}}"
PASSWORD="$(env_value GRAFANA_ADMIN_PASSWORD)"

# The password goes through stdin, so it is not visible in the process list
grafana() { printf 'user = "admin:%s"\n' "$PASSWORD" | curl -sS --fail --max-time 15 -K - "$@"; }

grafana "$GRAFANA_URL/api/dashboards/uid/exam-platform" >/dev/null
echo "ok: dashboard is loaded"

failed=0
while IFS= read -r query; do
    # Undo the JSON escapes and fill in the dashboard variable
    query="$(sed 's/\\"/"/g; s/\$application/.*/g' <<<"$query")"
    found=no
    for _ in 1 2 3 4 5 6; do
        if grafana -G "$GRAFANA_URL/api/datasources/proxy/uid/prometheus/api/v1/query" \
            --data-urlencode "query=$query" | grep -q '"value":\['; then
            found=yes
            break
        fi
        sleep 5
    done
    echo "$found: ${query:0:110}"
    [ "$found" = yes ] || failed=1
done < <(sed -n 's/.*"expr": "\(.*\)",\{0,1\}.*/\1/p' deploy/grafana/dashboards/exam-platform.json | sed 's/", "legendFormat.*//')

[ "$failed" = 0 ] || { echo "FAILED: some panels have no data" >&2; exit 1; }
echo "All panels have data."
