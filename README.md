# Seeker Scan & Pay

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

In the app: **Configure market proxy** → paste the HTTPS origin (no path). Hosted Devnet proxy: `https://seeker-proxy.vercel.app` (serves `POST /api/pay/intent` and `GET /api/token/:mint`; the CoinGecko key stays server-side in Vercel env vars).

**Fake Wallet (emulator):**

```sh
npx solana-mobile@0.6.0 device install fakewallet
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

See [docs/apk-release.md](docs/apk-release.md) for release builds and the GitHub Releases link placeholder.

---

## How CoinGecko API is used

- Keys live **only** on the Node backend (`COINGECKO_API_KEY` in `backend/.env`). Never in the APK, client env, or git.
- App sends **public mint addresses** to `GET /api/token/:mint` on your HTTPS proxy.
- Backend calls CoinGecko Pro onchain [token data by address](https://docs.coingecko.com/reference/token-data-contract-address), verifies the mint matches, and returns price / reported reserves + a plain-language signal.
- UI credits **Data by CoinGecko API** on live market cards and in the persistent footer. Offline fixtures are labeled and do **not** claim a live CG response.
- If the Analyst key is not configured, market lookup returns a clear offline/error state; QR parse and Devnet pay **intent** still work.

---

## How Solana Mobile / MWA is used

- **Seeker Connect** (Mobile Wallet Adapter) on chain `solana:devnet`.
- **Connect** + **Sign test message** — human-readable challenge; not a payment.
- **Scan / QR** — local decode of mint or Solana Pay URI (`docs/evidence/live-devnet-payment-qr.png`).
- **Live pay intent** — backend `POST /api/pay/intent` fetches a **real** Devnet recent blockhash and returns an **unsigned** SOL transfer. The app calls `signAndSendTransactions`; only a wallet-returned signature is shown as confirmation. No fabricated sigs or balances.
- SPL / Jupiter → USDC settle is **not** wired yet (honest 501 / in-app warning).
- Identity URI defaults to `https://seeker-scan-pay.example` (unverified). Production builds: `-PseekerIdentityOrigin=https://your-domain` + Digital Asset Links.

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
| `02-market-attribution.png` | CG card + **Data by CoinGecko API** (or labeled offline fixture if key deferred) |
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
- **Install (debug APK, Devnet demo build):** [seeker-scan-pay-v0.2.0-debug.apk](https://github.com/dcablorh/Seeker/releases/download/v0.2.0-hackathon/seeker-scan-pay-v0.2.0-debug.apk) — release page: https://github.com/dcablorh/Seeker/releases/tag/v0.2.0-hackathon (debug-signed; for Fake Wallet / Seeker Devnet demos).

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
