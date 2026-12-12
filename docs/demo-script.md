# ≤3 min demo script — Seeker Scan & Pay

**Network:** solana:devnet (no cash value)  
**Honesty:** Intent/QR proven in CI/repo; **MWA connect + sign must run on phone/emulator** (Royale).

## Storyboard

| Time | On camera | Say |
|------|-----------|-----|
| 0:00–0:20 | Install APK from Release or `adb install` | Native Android Seeker companion — not a website wrap. |
| 0:20–0:50 | Wallet section → Connect Fake Wallet / Seeker | Mobile Wallet Adapter on Devnet. Empty test wallet. |
| 0:50–1:20 | Scan `docs/evidence/live-devnet-payment-qr.png` or **Use live devnet SOL payment** | Local QR decode → transfer preview (recipient, 0.001 SOL). |
| 1:20–1:50 | Optional mint + HTTPS proxy (if Analyst key set) | CoinGecko price/reserves via backend only. Point at **Data by CoinGecko API**. If no key: show offline/error honesty. |
| 1:50–2:30 | **Prepare & sign live payment** → wallet sheet | Backend built unsigned tx with real blockhash; wallet alone confirms. |
| 2:30–3:00 | Signature / explorer link or clear decline | No keys in APK; Devnet; end. |

## Cut if behind

Ship: install → connect → scan live SOL QR → prepare intent → **sign on device**. Skip SPL/USDC and NFC.

## Pre-roll checklist

- [ ] APK installed; Fake Wallet only on disposable emulator
- [ ] Backend HTTPS origin configured in app (pay intent)
- [ ] `npm run prove:pay` green beforehand (optional B-roll of JSON evidence)
- [ ] Attribution footer visible
