<div align="center">

# QRious

**Read a Solana QR code, see who gets paid and what the token is worth, then sign on Devnet from your wallet.**

[![live demo: seeker-proxy.vercel.app](https://img.shields.io/badge/live%20demo-seeker--proxy.vercel.app-2ea44f?style=flat-square)](https://seeker-proxy.vercel.app/)
[![demo video: YouTube](https://img.shields.io/badge/demo%20video-YouTube-d73a49?style=flat-square)](https://youtu.be/Sr5w-Vqv0p8)
[![track: Seeker Mobile Apps](https://img.shields.io/badge/track-Seeker%20Mobile%20Apps-5a4fcf?style=flat-square)](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/)
[![tests: 15 backend, 25 core passing](https://img.shields.io/badge/tests-15%20backend,%2025%20core%20passing-brightgreen?style=flat-square)](#evidence)
[![download: Devnet APK v0.4.3](https://img.shields.io/badge/download-Devnet%20APK%20v0.4.3-3ddc84?style=flat-square)](https://github.com/dcablorh/qrious/releases/tag/v0.4.3-hackathon)
[![network: Solana Devnet](https://img.shields.io/badge/network-Solana%20Devnet-9945ff?style=flat-square)](#solana-and-mobile-wallet-adapter)
[![data by: CoinGecko API](https://img.shields.io/badge/data%20by-CoinGecko%20API-8cc351?style=flat-square)](https://www.coingecko.com/en/api)

<a href="https://youtu.be/Sr5w-Vqv0p8"><img src="https://img.youtube.com/vi/Sr5w-Vqv0p8/hqdefault.jpg" alt="Watch the QRious demo video" width="480"></a>

[**Live demo**](https://seeker-proxy.vercel.app/) · [**Watch the demo video**](https://youtu.be/Sr5w-Vqv0p8) · [**Seeker Mobile Apps track**](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/)

</div>

QRious is a native Android app (Kotlin, Jetpack Compose) for the Solana Mobile / Seeker track. It decodes Solana Pay requests and token mints on the device, shows CoinGecko on-chain market and risk data for the token, and hands native SOL payments to the wallet over Mobile Wallet Adapter.

[Download the Devnet APK (v0.4.3)](https://github.com/dcablorh/qrious/releases/download/v0.4.3-hackathon/qrious-v0.4.3-debug.apk) · [Release notes](https://github.com/dcablorh/qrious/releases/tag/v0.4.3-hackathon) · [Practice QR](docs/evidence/live-devnet-payment-qr.png) · [Screenshots](docs/screenshots/README.md)

**APK SHA-256:** `e05919b5a5f18a3053346070fa4121db22d4a611397a34c3b41cf1bbb9f6c7b2`

**Real-phone check:** on 15 Dec 2026 the app's **Connect with Phantom (deeplink)** button connected Phantom on one real Android phone and showed the connected address (`Connected: 41wq…V2gk`). That screenshot is the only real-phone check so far; it does not cover signing or payments. See [the screenshot](docs/evidence/phantom-real-phone-connect.jpg).

<img src="docs/evidence/phantom-real-phone-connect.jpg" width="240" alt="QRious on a real Android phone showing a connected Phantom address">

QRious is the product name. The repository is `dcablorh/qrious` (earlier working name: Seeker Scan & Pay), and the hosted proxy keeps the `seeker-proxy` project name.

Submitted to the Superteam Earn **Long Tail** hackathon (Superteam x CoinGecko). Data by CoinGecko API.

## What judges can verify

| Criterion | What QRious does | Where to look |
|---|---|---|
| **Usefulness** | Puts one review step between a QR code and a signing prompt. It shows the recipient, amount and mint the code actually contains, adds CoinGecko market and risk data for the token, and only then opens the wallet. Missing data stays marked as unavailable. | [Problem](#problem) · [Judge quick start](#judge-quick-start) |
| **CoinGecko API** | A hosted proxy keeps the key server-side and calls four CoinGecko on-chain endpoints. It turns them into plain-language risk flags and skips young pools whose reported reserves are far above their 24h volume. Every live result is credited **Data by CoinGecko API**. | [How CoinGecko data drives it](#how-coingecko-data-drives-it) |
| **Solana integration** | Mobile Wallet Adapter connect, reauthorize, sign message and sign-and-send; unsigned Devnet transfers built inside the wallet session; a Seeker Genesis Token and SKR check; published Digital Asset Links. The app and backend never hold keys. | [Solana and Mobile Wallet Adapter](#solana-and-mobile-wallet-adapter) |
| **Technical depth** | A native Android app with on-device QR and Solana Pay parsing, a proxy with 15 passing tests, 25 passing Android core parser checks, 6 finalized Devnet payments, and a secret scan over git history and the APK. | [Evidence](#evidence) |

## Architecture

```mermaid
flowchart LR
  QR["Solana Pay QR or token mint"] --> App["QRious Android app: decode on device"]
  App -->|"public mint"| Proxy["Hosted proxy, key kept server-side"]
  Proxy -->|"token, info, pools, 24h change"| CG["CoinGecko API"]
  Proxy -->|"risk flags and market card"| App
  App -->|"unsigned Devnet transfer request"| Proxy
  App <-->|"Mobile Wallet Adapter: connect, sign message, sign and send"| Wallet["Wallet app"]
  Wallet -->|"signed transaction"| Dev["Solana Devnet"]
  Proxy -->|"Seeker Genesis Token and SKR check"| Main["Solana RPC"]
```

## Screenshots

Captured with `adb exec-out screencap` on 14 Dec 2026 from an Android 11 emulator running the debug APK and the Solana Mobile Fake Wallet. Nothing here is a mockup. [Details for each capture](docs/screenshots/README.md).

| | |
|---|---|
| <img src="docs/screenshots/01-wallet-authorize.png" width="240" alt="Wallet authorization prompt opened over Mobile Wallet Adapter"> | <img src="docs/screenshots/02-connected-seeker-signals.png" width="240" alt="Connected Devnet account and the Seeker Genesis Token / SKR check"> |
| <sub>Wallet authorization prompt opened over Mobile Wallet Adapter</sub> | <sub>Connected Devnet account and the Seeker Genesis Token / SKR check</sub> |
| <img src="docs/screenshots/03-wallet-sign-message.png" width="240" alt="Wallet prompt for the test message"> | <img src="docs/screenshots/04-signed-message.png" width="240" alt="Returned message signature"> |
| <sub>Wallet prompt for the test message</sub> | <sub>Returned message signature</sub> |
| <img src="docs/screenshots/05-transfer-preview.png" width="240" alt="Transfer preview for a 0.001 SOL Devnet request"> | <img src="docs/screenshots/06-wallet-transaction-review.png" width="240" alt="Wallet transaction review screen"> |
| <sub>Transfer preview for a 0.001 SOL Devnet request</sub> | <sub>Wallet transaction review screen</sub> |
| <img src="docs/screenshots/07-devnet-receipt.png" width="240" alt="Devnet receipt with the wallet-returned signature"> | <img src="docs/screenshots/08-market-skr.png" width="240" alt="SKR market card with CoinGecko data and attribution"> |
| <sub>Devnet receipt with the wallet-returned signature</sub> | <sub>SKR market card with CoinGecko data and attribution</sub> |

## Problem

A payment QR sticker and the payment it encodes are two different things. The [FTC has warned about scammers placing their own QR codes over real ones](https://www.wsmv.com/2026/09/08/look-twice-before-you-scan-scammers-are-replacing-qr-codes-parking-lots-feds-warn-heres-what-know/) (news report). Token QR codes have the same problem: a familiar name or symbol says nothing about the mint behind it. Most wallets open straight into a signing prompt, so people sign before checking the recipient, the amount, or whether the token has real liquidity.

QRious puts one review step in between. It shows what the code says (recipient, amount, mint), adds CoinGecko market and risk data for the token, and only then opens the wallet. It does not verify who placed a code or who controls an address. Missing data stays marked as unavailable.

## Judge quick start

1. Install the [v0.4.3 APK](https://github.com/dcablorh/qrious/releases/tag/v0.4.3-hackathon) on an Android device or emulator (`adb install qrious-v0.4.3-debug.apk`).
2. Install a Devnet test wallet. We used the Solana Mobile [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/tree/main/android/fakewallet) (build it from that repo, or use any MWA wallet set to Devnet).
3. Open QRious, tap **Wallet test**, then **Connect**. Approve **Authorize** in the wallet. The app shows the connected address and, when found, Seeker perk badges for it.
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

- Wallet connection uses the official Mobile Wallet Adapter Kotlin client (`mobile-wallet-adapter-clientlib-ktx` 2.2.1, `MobileWalletAdapter` + `ActivityResultSender`, Devnet) in `MwaWallet.kt` and `MainViewModel.kt`. Connect, reauthorize, sign message and sign-and-send all go through the wallet; the app and backend never hold keys.
- Built on the standard `solana-wallet:` association with wallet-neutral connect prompts, so any Mobile Wallet Adapter wallet can be used. Tested with the Solana Mobile Fake Wallet over Mobile Wallet Adapter, and with Phantom through the deeplink connect below.
- **Connect with Phantom (deeplink)** is an alternative that does not use a Mobile Wallet Adapter session: it follows Phantom's documented deeplink protocol (connect, signMessage, signAndSendTransaction) with an x25519 / XSalsa20-Poly1305 box in `PhantomLink.kt` and `NaclBox.kt`, and returns to the app through the `qrious://phantom` redirect. The crypto is unit-tested against a libsodium vector.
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
| Test environment | Android 11 (API 30) software emulator with the Solana Mobile Fake Wallet. The six Devnet payments used a Fake Wallet test build that signs and submits as soon as the request arrives, because manual approval on the slow emulator outlasted Devnet's ~40-second blockhash window |
| Backend tests (`npm test`) | 15 of 15 pass (proxy routes, pool filter, Seeker check, pay intent, web build) |
| Android core scan-parser checks | 25 of 25 pass (`scripts/test-android-core.sh`) |
| Devnet payments via the app | 6 finalized transactions (table above) |
| MWA connect and sign message | Approved by hand in the stock Solana Mobile Fake Wallet; screenshots 01–04 |
| Secret scan | gitleaks over all git history and the unzipped APK: no leaks; `scripts/check-apk.sh` passes (no CoinGecko key or header in the APK) |
| Live proxy | `/api/token`, `/api/seeker`, `/api/pay/intent` and `assetlinks.json` checked on 14 Dec 2026 |

## Built beyond the template and since 1 December

QRious started from the [official Solana Mobile template](docs/official-template.md) (Compose + Seeker Connect). Everything below was added during the hackathon (1–15 Dec 2026):

- QR photo and paste input with Solana Pay / mint parsing: `ScanInput.java`, `QrPhoto.java`, `QrText.java`, `ScanPhotoProvider.java`
- Review screen, transfer preview, receipts and market cards: `ScanPanel.kt`, `FieldUi.kt`, `MainActivity.kt`
- CoinGecko proxy with risk flags, inflated-pool filter and attribution: `backend/server.mjs`
- Devnet payment intents and the in-session prepare step: `backend/pay.mjs`, `PayClient.java`, `MainViewModel.kt`
- Seeker Genesis Token and SKR check, shown as an optional perks card that stays hidden if the lookup fails: `backend/seeker.mjs`, `SeekerClient.java`
- Wallet connection through the official Mobile Wallet Adapter Kotlin client and a Phantom deeplink option, with clear messages when a request is cancelled in the wallet: `MwaWallet.kt`, `PhantomLink.kt`, `NaclBox.kt`, `MainViewModel.kt`
- Digital Asset Links, web landing page, tests (`test/`, `mobile-core-tests/`)

## dApp Store and SKR readiness

- Native Android app with its own package (`io.longtail.seeker.official`), no WebView.
- Wallet access only through MWA; dApp identity published at `seeker-proxy.vercel.app/.well-known/assetlinks.json`.
- SKR is the first live token in the lookup list, and connected users with a Seeker Genesis Token or an SKR balance see extra perk badges; everyone else sees a neutral note that Seeker perks are optional.
- The APK is a debug build for the Devnet demo.

## Scope and limitations

- Payments are native SOL on Devnet, the demo network. SPL and USDC requests are previewed but not settled.
- The receipt shows the signature the wallet returned. The app does not yet poll the chain for confirmation; the transaction links above were checked on-chain separately.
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

## Team and track

- **Track:** [Seeker Mobile Apps](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/), Long Tail hackathon (Superteam x CoinGecko).
- **Built by:** Godrich Armah ([RicheySon](https://github.com/RicheySon)) and [dcablorh](https://github.com/dcablorh), as the [commit history](https://github.com/dcablorh/qrious/commits/main) shows.
- **Track specification:** [github.com/RicheySon/ideas/tree/main/tracks/05-seeker-scan-and-pay](https://github.com/RicheySon/ideas/tree/main/tracks/05-seeker-scan-and-pay)
- **Data attribution:** Data by CoinGecko API.

## Attribution

Market data: **Data by CoinGecko API** ([CoinGecko](https://www.coingecko.com/en/api)). Wallet connection: Solana Mobile Mobile Wallet Adapter and Phantom deeplinks. Starting point: the official Solana Mobile template ([license](docs/LICENSE-SOLANA-TEMPLATE.txt)).
