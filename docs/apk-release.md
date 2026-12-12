# APK build & GitHub Release

## Debug APK (local / emulator)

```sh
./gradlew :app:assembleDebug
./scripts/check-apk.sh
# or: ./scripts/assert-no-key-in-apk.sh
```

Output: `app/build/outputs/apk/debug/app-debug.apk` (debug-signed; fine for Fake Wallet demos).

## Release APK (submission)

1. Create a release keystore **outside git** (never commit `.jks` / `.keystore`).
2. Configure signing in a local `keystore.properties` or CI secrets (not in this repo).
3. Build:

```sh
./gradlew :app:assembleRelease
./scripts/assert-no-key-in-apk.sh app/build/outputs/apk/release/app-release.apk
```

4. Optional identity for wallets:

```sh
./gradlew :app:assembleRelease -PseekerIdentityOrigin=https://YOUR_DOMAIN
```

Host Digital Asset Links for that origin per [Solana Mobile docs](https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter).

## GitHub Release

**Install / Releases page:** https://github.com/dcablorh/Seeker/releases/tag/v0.2.0-hackathon  
**Direct APK (debug, Devnet demo):** https://github.com/dcablorh/Seeker/releases/download/v0.2.0-hackathon/seeker-scan-pay-v0.2.0-debug.apk  

When an APK is ready:

1. Tag (example): `v0.2.0-hackathon`
2. Create a Release on that tag
3. Upload `app-release.apk` (or the debug APK if explicitly labeled “debug demo only”)
4. Paste the **asset URL** into the README “Public install link” line (replace the placeholder)

Until then, judges build from source with the Setup section in the README.

## Key hygiene

`scripts/check-apk.sh` / `assert-no-key-in-apk.sh` fail if the APK contains:

- `COINGECKO_API_KEY`
- `x-cg-pro-api-key`
- `pro-api.coingecko.com`
