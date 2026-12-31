#!/bin/bash
# Rebuilds the frontend (via tools/build-ui.sh) and starts the Spring Boot app locally (-Pfast: no Error Prone, NullAway, formatting, or test compilation).
#   tools/run.sh                 rebuilds frontend/dist and runs on port 8080
#   tools/run.sh --port <port>   runs on a different port (also accepts PORT=<port>)
#   tools/run.sh --skip-install  skips `npm install` when frontend/node_modules is missing
set -euo pipefail

cd "$(dirname "$0")/.."

port="${PORT:-8080}"
build_args=()

while [ "$#" -gt 0 ]; do
  case "$1" in
    --port|-p)
      [ "$#" -ge 2 ] || { echo "run: --port requires a value" >&2; exit 2; }
      port="$2"
      shift 2
      ;;
    --skip-install)
      build_args+=("$1")
      shift
      ;;
    --help|-h)
      sed -n '2,5p' tools/run.sh | sed 's/^# \{0,1\}//'
      exit 0
      ;;
    *)
      echo "run: unknown option '$1' (try --help)" >&2
      exit 2
      ;;
  esac
done

if [ "${#build_args[@]}" -gt 0 ]; then
  tools/build-ui.sh "${build_args[@]}"
else
  tools/build-ui.sh
fi

if [ -f plans/local-plan.json ]; then
  (
    for _ in $(seq 1 120); do
      kill -0 "$$" 2>/dev/null || exit 0
      if curl -sf "http://localhost:${port}/api/v1/plans" >/dev/null 2>&1; then
        curl -sf -o /dev/null -X POST "http://localhost:${port}/api/v1/projections" \
          -H 'Content-Type: application/json' \
          --data-binary @plans/local-plan.json || true
        exit 0
      fi
      sleep 0.5
    done
  ) </dev/null >/dev/null 2>&1 &
fi

PORT="$port" exec ./mvnw -Pfast spring-boot:run
