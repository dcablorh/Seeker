#!/usr/bin/env bash
# Alias for judges / CI: ensure CoinGecko secrets never ship in the APK.
set -euo pipefail
exec "$(dirname "$0")/check-apk.sh" "$@"
