# QRious

Formerly **Copper Slip**. The published v0.3.0 APK predates the rename and retains its old app and wallet labels.

**Submission description:** A native Android tool that reads a Solana QR and shows the mint, payment details and live market context before the user opens a wallet.

**Track:** [Seeker Mobile Apps](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/)

## Why this matters

Someone at a checkout counter can scan a QR faster than they can inspect its contents. QRious surfaces what the code asks for: the exact mint or payment recipient and the amount. If it is a token, the app can fetch market and safety signals. For supported Devnet SOL requests, the user can review the prepared transfer before choosing whether to approve it in a compatible wallet.

| What the judge can check | How to verify |
|---|---|
| Native scan and review | Install the Android APK, then photograph a Solana QR or paste the same contents into the scanner. Compare the decoded details. |
| Real market lookup | Use a token mint such as SOL, JUP or JitoSOL. Inspect the CoinGecko attribution, lookup time, market metrics and separately displayed safety signals. |
| Wallet handoff | Open the Devnet SOL request. Check the destination and amount before wallet approval. The archived intent shows an unsigned transfer, so it does not establish payment. |

**If the landing page is unavailable:** Use the [Android release](https://github.com/dcablorh/Seeker/releases/tag/v0.3.0-hackathon), [Devnet QR](docs/evidence/live-devnet-payment-qr.png), [captured unsigned Devnet response](docs/evidence/pay-intent-devnet.json) and [walkthrough](docs/demo-script.md). The APK is an earlier build. The repository has newer scanner code. Review the [native scanner](app/src/main/java/io/longtail/seeker/ScanPanel.kt) and [payment-intent builder](backend/pay.mjs).

### How CoinGecko API is used

CoinGecko supplies price, liquidity, volume, price change and token safety signals through a server proxy.

### How Solana Mobile is used

The Kotlin Compose app uses Solana Mobile Wallet Adapter for wallet handoff. The backend uses `@solana/web3.js` and a recent Devnet blockhash to serialize a native SOL transfer for the wallet. The Android scan and wallet-signing sequence still needs a fresh device recording. The hosted `/app` route was unavailable in the latest browser check.

**Deployed program used by the project:** Solana System Program on Devnet, `11111111111111111111111111111111`. The native transfer instruction invokes this built-in program. The recipient in the evidence is a wallet address. [Devnet Explorer](https://explorer.solana.com/address/11111111111111111111111111111111?cluster=devnet) · [Solana program reference](https://solana.com/developers/docs/core/programs/builtin-programs)

### Built during the December 1–15 window

The official-template Android scanner, CoinGecko proxy, native scan review and unsigned Devnet payment-intent path. See the [template provenance](docs/official-template.md).

**Judging focus:** Demonstrate the native camera and the exact mint or recipient, then connect and sign on Android through Mobile Wallet Adapter.

**Pitch:** “Scan the QR and read what it asks for before opening a wallet. QRious makes the encoded details and market evidence visible on Android.”

Native Android (Kotlin / Jetpack Compose) companion for Long Tail **Seeker Mobile Apps**: scan a Solana mint or Solana Pay QR → CoinGecko-backed market context via a **server proxy** → Mobile Wallet Adapter on **solana:devnet**. Not a PWA or WebView wrap.

**Track:** [Seeker Mobile Apps with CoinGecko data](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/) · **Network:** Devnet (no cash value)

---

## Setup

**Prereqs:** JDK 21, Android Studio with API 37 SDK, Node 20+, disposable emulator (or device).

```sh
git clone https://github.com/dcablorh/Seeker.git
cd Seeker
cp backend/.env.example backend/.env   # leave COINGECKO_API_KEY empty until Analyst key is available
npm install
npm test
./gradlew :app:assembleDebug
./scripts/check-apk.sh                 # asserts no CoinGecko key/header markers in the APK
```

**Backend (HTTPS required for the app):**

```sh
# backend/.env — secrets stay on the server only
COINGECKO_API_KEY=          # deferred / optional for QR+pay-intent demo
SOLANA_NETWORK=devnet
SOLANA_RPC_URL=https://api.devnet.solana.com
npm run serve               # then expose with a team HTTPS tunnel
```

The app ships with the hosted Devnet proxy **prefilled**: `https://seeker-proxy.vercel.app` (serves `POST /api/pay/intent` and `GET /api/token/:mint`; the CoinGecko key stays server-side in Vercel env vars). Live lookups work on first launch. To use your own backend, open **Configure market proxy** and paste a different HTTPS origin (no path), or clear the field to stay offline.

**Fake Wallet (emulator):**

```sh
npx solana-mobile@0.6.0 device install fakewallet
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

See [docs/apk-release.md](docs/apk-release.md) for release builds and the GitHub Release download.

---

## How CoinGecko API is used

- Keys live **only** on the Node backend (`COINGECKO_API_KEY` in `backend/.env`). Never in the APK, client env, or git.
- App sends **public mint addresses** to `GET /api/token/:mint` on your HTTPS proxy.
- Backend calls three CoinGecko Pro onchain endpoints in parallel (30 s cache, server-side key):
  - `/onchain/networks/solana/tokens/{mint}?include=top_pools`: [token data](https://docs.coingecko.com/reference/token-data-contract-address) (price, total reserves, 24h volume, market cap) plus the top 3 pools (name, DEX, reserves, 24h volume).
  - `/onchain/networks/solana/tokens/{mint}/info`: security and holder signals (mint/freeze authority, honeypot flag, GT score, GT verified, holder count, top-10 holder share).
  - `/onchain/simple/networks/solana/token_price/{mint}?include_24hr_price_change=true`: 24h price change.
- The response verifies the mint matches and returns `priceUsd`, `reserveUsd`, `volume24hUsd`, `priceChange24hPct`, `topPool`, `safety`, plain-language `flags`, a `decision`, `completeness` with an `unavailable` list, and `attribution: "Data by CoinGecko API"`. If an enrichment call fails, that field is `null` and listed in `unavailable`. Nothing is filled in.
- Live check (Dec 12, 2026): `GET https://seeker-proxy.vercel.app/api/token/So11111111111111111111111111111111111111112` and `.../DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263` (BONK) both return `"completeness": "complete"`.
- UI credits **Data by CoinGecko API** on live market cards and in the persistent footer. Market lookup errors show a recovery action without synthetic figures.
- If the Analyst key is not configured, market lookup returns a clear offline/error state; QR parse and Devnet pay **intent** still work.

---

## How Solana Mobile / MWA is used

- **Seeker Connect** (Mobile Wallet Adapter) on chain `solana:devnet`.
- **Connect** + **Sign test message** — human-readable challenge; not a payment.
- **Scan / QR** — local decode of mint or Solana Pay URI (`docs/evidence/live-devnet-payment-qr.png`).
- **Live pay intent** — backend `POST /api/pay/intent` fetches a **real** Devnet recent blockhash and returns an **unsigned** SOL transfer. The app calls `signAndSendTransactions`; only a wallet-returned signature is shown as confirmation. No fabricated sigs or balances.
- SPL / Jupiter → USDC settle is **not** wired yet (honest 501 / in-app warning).
- Wallet identity in new builds: **QRious** (the released v0.3.0 APK still shows **Seeker Scan & Pay**), URI `https://seeker-proxy.vercel.app`, icon `/icon.png` (served by the proxy). Override with `-PseekerIdentityOrigin=https://your-domain` and host Digital Asset Links there for verified production builds.

Reproducible intent proof (no device required):

```sh
npm run prove:pay   # → docs/evidence/pay-intent-devnet.json
```

**Device MWA connect / sign / video is required on a phone or emulator** (Royale owns that capture).

---

## Screenshots

Place files under [docs/screenshots/](docs/screenshots/) (see that folder’s README):

| File | Content |
|------|---------|
| `01-home-scan.png` | Home + capture / live SOL payment preview |
| `02-market-attribution.png` | CG card + **Data by CoinGecko API** |
| `03-wallet-connect.png` | MWA connect on Devnet (**device**) |
| `04-pay-intent-sign.png` | Prepare & sign live payment (**device**) |

Until device captures land, judges can use QR fixtures + intent JSON under [docs/evidence/](docs/evidence/).

---

## ≤3 min demo script

Full storyboard: [docs/demo-script.md](docs/demo-script.md)

| Time | Beat |
|------|------|
| 0:00–0:20 | Install APK; native Android (not a website); Devnet badge honesty |
| 0:20–0:50 | **MWA connect** Fake Wallet / Seeker (**device required**) |
| 0:50–1:20 | Scan or paste live Devnet SOL payment QR; show transfer preview |
| 1:20–1:50 | Optional: mint → CoinGecko proxy card + attribution (**key when available**) |
| 1:50–2:30 | **Prepare & sign live payment** — unsigned intent → wallet sign (**device required**) |
| 2:30–3:00 | Receipt / signature from wallet only; “keys never on device”; Data by CoinGecko API |

Intent/QR path is already proven in-repo (`npm run prove:pay`). **Connect + sign must be filmed on phone/emulator.**

---

## APK / release

- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Key-in-APK check: `./scripts/check-apk.sh` (also `./scripts/assert-no-key-in-apk.sh`)
- **Install (debug APK v0.3.0, Devnet demo build):** [seeker-scan-pay-v0.3.0-debug.apk](https://github.com/dcablorh/Seeker/releases/download/v0.3.0-hackathon/seeker-scan-pay-v0.3.0-debug.apk). Release page: https://github.com/dcablorh/Seeker/releases/tag/v0.3.0-hackathon (debug-signed; for Fake Wallet / Seeker Devnet demos; hosted proxy prefilled).
- SHA-256: `f31b65e58736589755acc41adfa4d9135e34dd88e7776aa54f5d8ed6f865433c`
- Previous build: [v0.2.0-hackathon](https://github.com/dcablorh/Seeker/releases/tag/v0.2.0-hackathon) (required manual proxy setup).

Details: [docs/apk-release.md](docs/apk-release.md).

---

## Security

- No private keys or Analyst keys in the repo or APK.
- `.gitignore` excludes `.env`, keystores, APKs.
- Server signs nothing with user keys; wallet signs on device.

## Attribution

In-app: **Data by CoinGecko API**. Devnet has no cash value.

## What’s deferred / stretch

- Analyst CoinGecko key (Royale deferred) — market live card waits on it.
- Device MWA sign + ≤3 min submission video (Royale).
- SPL/USDC settle, NFC, dApp Store / SKR / Genesis notes.

[Official template provenance](docs/official-template.md) · Seeker track only (not Consumer).
