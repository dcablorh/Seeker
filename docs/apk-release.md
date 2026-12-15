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

**Latest release (v0.4.3, Devnet demo):** https://github.com/dcablorh/qrious/releases/tag/v0.4.3-hackathon  
**Direct APK (debug build):** https://github.com/dcablorh/qrious/releases/download/v0.4.3-hackathon/qrious-v0.4.3-debug.apk  
**SHA-256:** `e05919b5a5f18a3053346070fa4121db22d4a611397a34c3b41cf1bbb9f6c7b2`

What v0.4.3 contains:

- Wallet connection through the official Mobile Wallet Adapter Kotlin client (`mobile-wallet-adapter-clientlib-ktx` 2.2.1), plus a **Connect with Phantom (deeplink)** option that returns through the `qrious://phantom` redirect.
- The Seeker card is an optional "Seeker perks" card: a Genesis Token badge and SKR balance when the connected wallet has them, a neutral note when it does not, and hidden if the lookup fails.
- Connect, sign and send requests cancelled in the wallet show a clear message and clear any earlier result.
- The hosted proxy `https://seeker-proxy.vercel.app` is prefilled as the market and pay-intent origin. You can edit or clear it under **Configure market proxy**. It contains no API key.
- The market card shows 24h volume, 24h price change, top pool and DEX, CoinGecko security signals (mint/freeze authority, honeypot, GT score, top-10 holders) and flags, with **Data by CoinGecko API**.

The hosted proxy serves `GET /api/token/:mint` (which combines the CoinGecko on-chain token, info, pools and token-price endpoints), `GET /api/seeker/:owner` (Seeker Genesis Token and SKR check) and `POST /api/pay/intent` (an unsigned Devnet SOL transfer).

Earlier builds: [v0.4.2](https://github.com/dcablorh/qrious/releases/tag/v0.4.2-hackathon), [v0.4.0](https://github.com/dcablorh/qrious/releases/tag/v0.4.0-hackathon), [v0.3.0](https://github.com/dcablorh/qrious/releases/tag/v0.3.0-hackathon).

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
