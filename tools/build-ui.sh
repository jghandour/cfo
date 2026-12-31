#!/bin/bash
# Rebuilds the frontend into frontend/dist without restarting Spring Boot.
#   tools/build-ui.sh                 installs frontend dependencies if missing, then builds
#   tools/build-ui.sh --skip-install  skips `npm install` when frontend/node_modules is missing
set -euo pipefail

cd "$(dirname "$0")/.."

skip_install=false

while [ "$#" -gt 0 ]; do
  case "$1" in
    --skip-install)
      skip_install=true
      shift
      ;;
    --help|-h)
      sed -n '2,4p' tools/build-ui.sh | sed 's/^# \{0,1\}//'
      exit 0
      ;;
    *)
      echo "build-ui: unknown option '$1' (try --help)" >&2
      exit 2
      ;;
  esac
done

if [ ! -d frontend/node_modules ] && ! $skip_install; then
  npm --prefix frontend install
fi

npm --prefix frontend run build
