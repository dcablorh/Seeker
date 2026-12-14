# ≤3 min demo script — QRious

The released v0.3.0 APK predates the rename; its old labels are expected in a recording.

## 60-second judging cut

| Time | What to say and show |
|---|---|
| 0–10 seconds | A Solana QR can ask for money before someone has had a chance to read its recipient and amount. |
| 10–40 seconds | On Android, scan a token mint and point to the live market source. Open the Devnet payment request and review its recipient and amount. |
| 40–60 seconds | On a device with a compatible wallet, show the approval prompt. Show a returned signature only if the wallet actually returns one. Report settlement only if independently checked. |

**If the live demo is down:** Use the Devnet QR and the captured unsigned payment intent. These prove the payload and server response. Device scan and wallet approval still require a live device run.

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
