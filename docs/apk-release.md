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

**Install / Releases page:** https://github.com/dcablorh/Seeker/releases/tag/v0.3.0-hackathon  
**Direct APK (debug v0.3.0, Devnet demo):** https://github.com/dcablorh/Seeker/releases/download/v0.3.0-hackathon/seeker-scan-pay-v0.3.0-debug.apk  
**SHA-256:** `f31b65e58736589755acc41adfa4d9135e34dd88e7776aa54f5d8ed6f865433c`

What changed in v0.3.0 (versionCode 2):

- Hosted proxy `https://seeker-proxy.vercel.app` is prefilled as the market and pay-intent origin. You can still edit or clear it under **Configure market proxy**. It contains no API key.
- Wallet identity is **Seeker Scan & Pay** at `https://seeker-proxy.vercel.app` (icon `/icon.png`).
- The market card shows 24h volume, 24h price change, top pool and DEX, CoinGecko security signals (mint/freeze authority, honeypot, GT score, top-10 holders) and flags, with **Data by CoinGecko API**.

The hosted proxy serves `GET /api/token/:mint`, which combines `/onchain/networks/solana/tokens/{mint}?include=top_pools`, `/onchain/networks/solana/tokens/{mint}/info`, and `/onchain/simple/networks/solana/token_price/{mint}`. It also serves `POST /api/pay/intent`, which returns an unsigned Devnet SOL transfer.

Previous build: https://github.com/dcablorh/Seeker/releases/tag/v0.2.0-hackathon

To publish a new build:

1. Tag: `vX.Y.Z-hackathon`
2. Create a Release on that tag
3. Upload the APK (label debug builds "debug demo only")
4. Update the README install line and this section with the asset URL and SHA-256

## Key hygiene

`scripts/check-apk.sh` / `assert-no-key-in-apk.sh` fail if the APK contains:

- `COINGECKO_API_KEY`
- `x-cg-pro-api-key`
- `pro-api.coingecko.com`
