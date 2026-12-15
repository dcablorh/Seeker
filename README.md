# QRious

**Read a Solana QR code, see who gets paid and what the token is worth on CoinGecko, then sign on Devnet with your Solana wallet (Seeker wallet or any Mobile Wallet Adapter wallet).**

QRious is a native Android app (Kotlin, Jetpack Compose) for the Solana Mobile / Seeker track of the Long Tail hackathon. It decodes Solana Pay requests and token mints on the device, shows CoinGecko on-chain market and risk data for the token, and hands native SOL payments to the wallet over Mobile Wallet Adapter.

[Download the Devnet APK (v0.4.1)](https://github.com/dcablorh/qrious/releases/download/v0.4.1-hackathon/qrious-v0.4.1-debug.apk) · [Release notes](https://github.com/dcablorh/qrious/releases/tag/v0.4.1-hackathon) · [Practice QR](docs/evidence/live-devnet-payment-qr.png) · [Screenshots](docs/screenshots/README.md)

**APK SHA-256:** `031c23387d737a6f9914f135bfbc8781045bf9d4f86de8b907012651b37861dc`

> **Testing status (read before installing).** Everything was tested on a software-emulated Android 11 emulator, **not on a physical Seeker or any physical phone**. Connect and sign message were approved by hand in the stock Solana Mobile Fake Wallet. The six Devnet payments used a Fake Wallet test build that signs and submits as soon as the request arrives, because manual approval on the slow emulator outlasted Devnet's blockhash window. **No stock consumer wallet (Phantom, Solflare, Seed Vault) has been tested.** The APK is a debug build, not release-signed, and payments are native SOL on Devnet only. Details are under [Honest limitations](#honest-limitations).

## Problem

A payment QR sticker and the payment it encodes are two different things. The [FTC has warned about scammers placing their own QR codes over real ones](https://consumer.ftc.gov/consumer-alerts/2026/09/see-qr-code-parked-somewhere-dont-scan-ityet). Token QR codes have the same problem: a familiar name or symbol says nothing about the mint behind it. Most wallets open straight into a signing prompt, so people sign before checking the recipient, the amount, or whether the token has real liquidity.

QRious puts one review step in between. It shows what the code says (recipient, amount, mint), adds CoinGecko market and risk data for the token, and only then opens the wallet. It does not verify who placed a code or who controls an address. Missing data stays marked as unavailable.

## Judge quick start

1. Install the [v0.4.1 APK](https://github.com/dcablorh/qrious/releases/tag/v0.4.1-hackathon) on an Android device or emulator (`adb install qrious-v0.4.1-debug.apk`).
2. Install a Devnet test wallet. We used the Solana Mobile [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/tree/main/android/fakewallet) (build it from that repo, or use any MWA wallet set to Devnet).
3. Open QRious, tap **Wallet test**, then **Connect**. Approve **Authorize** in the wallet. The app shows the connected address and a Seeker Genesis Token / SKR check for it.
4. Tap **Sign test message** and approve it in the wallet. QRious shows the returned signature. This is not a payment.
5. Fund the wallet with a little Devnet SOL, open **More tools → Load Devnet SOL request** (or scan the [practice QR](docs/evidence/live-devnet-payment-qr.png)), check the 0.001 SOL preview, and tap **Review in Devnet wallet**. Approve in the wallet. The receipt shows the wallet-returned signature with an explorer link.
6. For market data, tap **More tools → Look up SKR** (or paste any Solana mint, e.g. `So11111111111111111111111111111111111111112`).

## How CoinGecko data drives it

The app sends a public mint to the hosted proxy (`https://seeker-proxy.vercel.app/api/token/:mint`). The proxy keeps the CoinGecko key server-side and calls the CoinGecko on-chain API:

| Endpoint | Used for | Code |
| --- | --- | --- |
| `/onchain/networks/solana/tokens/{mint}?include=top_pools` | price, FDV, market cap, 24h volume, top pools | `backend/server.mjs` |
| `/onchain/networks/solana/tokens/{mint}/info` | mint/freeze authority, GT score, holder concentration, honeypot flag | `backend/server.mjs` |
| `/onchain/networks/solana/tokens/{mint}/pools?sort=h24_volume_usd_liquidity_desc` | wider pool list for the reserve total and inflated-pool filter | `backend/server.mjs` |
| `/onchain/simple/networks/solana/token_price/{mint}` (24h change) | price change | `backend/server.mjs` |

The proxy turns these into one response with plain-language risk flags. It skips young pools whose reported reserves are far above their 24h volume (for example spoofed MONERO / SOL pools on the wSOL mint) and says how many it skipped. USD totals are rounded to cents. The app renders this in `app/src/main/java/io/longtail/seeker/MarketClient.java` and `ScanPanel.kt`, and every live result is credited **Data by CoinGecko API**. If a field is missing upstream, the app says so rather than filling it in.

## Solana and Mobile Wallet Adapter

- Wallet connection uses Solana Mobile's Seeker Connect 0.2.0 (MWA 2) in `app/src/main/java/com/kotlin_compose_minimal/MainViewModel.kt`. Connect, reauthorize, sign message and sign-and-send all go through the wallet; the app and backend never hold keys.
- For a native SOL request, `PayClient.java` asks the proxy (`POST /api/pay/intent`, `backend/pay.mjs`) for an unsigned System Program transfer with a fresh blockhash. The app builds that intent **inside** the wallet session, after the wallet has opened, so the blockhash isn't used up while the wallet starts.
- `GET /api/seeker/:owner` (`backend/seeker.mjs`, `SeekerClient.java`) checks mainnet for a Seeker Genesis Token (Token-2022 group member of `GT22s89n…`) and the SKR balance of the connected address.
- The proxy serves `/.well-known/assetlinks.json` for the app identity, so wallets can verify the dApp origin.

Devnet transfers sent through the app (0.001 SOL each from `AHEhwx…hZCg` to `9t9X14…o8ty`, all finalized; times are 14 Dec 2026, GMT):

| # | Time | Transaction |
| --- | --- | --- |
| 1 | 22:40 | [51wjDTBB…zawR5X](https://solscan.io/tx/51wjDTBBazdHDcAsWShMafhsJCGJVByY8k1HGGmnM3vMatCu9152fmZCrUhgTePAopdLLNdNAA8JehjATXzawR5X?cluster=devnet) |
| 2 | 22:42 | [62S9zBeb…tsAQ69](https://solscan.io/tx/62S9zBebzQCexbDHuDEXPtCsMEppM6HnZzEtWXb8wecp9SvvKuuvaRMnRDKjAvwHAGnwDkKPb2VGuJFUqStsAQ69?cluster=devnet) |
| 3 | 22:45 | [4LyzFNgL…kkSMzN](https://solscan.io/tx/4LyzFNgLpmR7jYTn8f3BSGStjnKnFd4cBk54JsJWhPeFzA9emUb1598fBycH58xVtRgK6BoTbyzySgv71GkkSMzN?cluster=devnet) |
| 4 | 22:48 | [hiGTapBd…YbNQQF](https://solscan.io/tx/hiGTapBdwh2EgH4HbH43q1A7P65PcvarhrSCS2akdkqcYUX2iAgsX8ny1FHFvptcdvZ7C3UnJUxvk5vh8YbNQQF?cluster=devnet) |
| 5 | 22:50 | [2brbAe49…YBbUKP](https://solscan.io/tx/2brbAe492Jx9gcrPf2FtoRuNCvVHn27ZkpdnscnzfMpTg3bzbWjFFouvnAvEvxn2hyzYLnPsz1Jf3vrGoxYBbUKP?cluster=devnet) |
| 6 | 22:52 | [2WQV3YyX…BD3oRM](https://solscan.io/tx/2WQV3YyXEGRh5dVEKjzGmVwvb72U4Z8BUwtnYVwSULtZJAgXptZFnxYLX49WbJPGuutwsPQNQr1LUPqNPcBD3oRM?cluster=devnet) |

## Evidence

| What | Result |
| --- | --- |
| Backend tests (`npm test`) | 15 of 15 pass (proxy routes, pool filter, Seeker check, pay intent, web build) |
| Android core scan-parser checks | 25 of 25 pass (`scripts/test-android-core.sh`) |
| Devnet payments via the app | 6 finalized transactions (table above) |
| MWA connect and sign message | Done on the emulator with the stock Fake Wallet; screenshots 01–04. Not yet run on a physical Seeker or with a stock consumer wallet |
| Screenshots | [docs/screenshots](docs/screenshots/README.md), captured with `adb screencap` |
| Secret scan | gitleaks over all git history and the unzipped APK: no leaks; `scripts/check-apk.sh` passes (no CoinGecko key or header in the APK) |
| Live proxy | `/api/token`, `/api/seeker`, `/api/pay/intent` and `assetlinks.json` checked on 14 Dec 2026 |

## Built beyond the template and since 1 December

QRious started from the [official Solana Mobile template](docs/official-template.md) (Compose + Seeker Connect). Everything below was added during the hackathon (1–15 Dec 2026):

- QR photo and paste input with Solana Pay / mint parsing: `ScanInput.java`, `QrPhoto.java`, `QrText.java`, `ScanPhotoProvider.java`
- Review screen, transfer preview, receipts and market cards: `ScanPanel.kt`, `FieldUi.kt`, `MainActivity.kt`
- CoinGecko proxy with risk flags, inflated-pool filter and attribution: `backend/server.mjs`
- Devnet payment intents and the in-session prepare step: `backend/pay.mjs`, `PayClient.java`, `MainViewModel.kt`
- Seeker Genesis Token and SKR check: `backend/seeker.mjs`, `SeekerClient.java`
- Digital Asset Links, web landing page, tests (`test/`, `mobile-core-tests/`)

## dApp Store and SKR readiness

- Native Android app with its own package (`io.longtail.seeker.official`), no WebView.
- Wallet access only through MWA; dApp identity published at `seeker-proxy.vercel.app/.well-known/assetlinks.json`.
- SKR is the first live token in the lookup list, and connected users see whether they hold a Seeker Genesis Token and SKR.
- Not done yet: a release-signed APK and a Solana dApp Store listing (needs the team's publisher key and listing assets).

## Honest limitations

- Payments are native SOL on Devnet only. SPL and USDC requests are previewed but not settled; there is no mainnet checkout.
- The receipt shows the signature the wallet returned. The app does not yet poll the chain for confirmation; the links above were checked on-chain separately.
- Testing ran on a software-emulated Android 11 emulator (no hardware acceleration). Connect and sign message were approved by hand in the stock Fake Wallet. For the six payments we used a Fake Wallet test build that signs and submits as soon as the request arrives, because manual approval on this slow emulator outlasted Devnet's ~40-second blockhash window. The app side of the flow is the same as on a phone. We have not tested on a physical Seeker.
- QRious shows what a code says. It cannot tell who placed a QR code or who controls an address.

## Run from source

Use Node.js 22, JDK 17 or later and Android SDK 37.

```sh
git clone https://github.com/dcablorh/qrious.git
cd qrious
npm ci
npm test
./gradlew :app:assembleDebug
./scripts/check-apk.sh
```

To run the proxy locally:

```sh
cp backend/.env.example backend/.env
# Set COINGECKO_API_KEY in backend/.env for live token lookups. Do not commit it.
node --env-file=backend/.env backend/server.mjs
```

Then enter your HTTPS proxy origin under **More tools → Configure market proxy**. See the [Android build and release guide](docs/apk-release.md) and the [demo walkthrough](docs/demo-script.md).

## Attribution

Market data: **Data by CoinGecko API** ([CoinGecko](https://www.coingecko.com/en/api)). Wallet connection: Solana Mobile Seeker Connect and Mobile Wallet Adapter. Starting point: the official Solana Mobile template ([license](docs/LICENSE-SOLANA-TEMPLATE.txt)). Built for the [Long Tail hackathon's Seeker Mobile Apps track](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/).
