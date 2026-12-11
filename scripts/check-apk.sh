#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
apk=${1:-app/build/outputs/apk/debug/app-debug.apk}
python3 - "$apk" <<'PY'
import re, sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    names = z.namelist()
    root = z.read("AndroidManifest.xml")
    dex = b"".join(z.read(n) for n in names if re.fullmatch(r"classes[0-9]*\.dex", n))
    assert dex, "missing Android application code"
    for symbol in (b"com/kotlin_compose_minimal/MainActivity", b"io/longtail/seeker/QrText"):
        assert symbol in dex, f"missing {symbol!r}"
    secret_markers = (b"COINGECKO_API_KEY", b"x-cg-pro-api-key", b"pro-api.coingecko.com")
    for name in names:
        data = z.read(name)
        assert not any(mark in data for mark in secret_markers), f"server-only marker found in {name}"
    print("APK has native launcher / QR decoder and no known server-only CoinGecko key/header markers.")
PY
