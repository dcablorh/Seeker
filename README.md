# QRious

**See what a QR code is asking before you pay.**

QRious is a native Android app for reading Solana payment requests and looking up tokens before you open your wallet. Scan a QR code with your camera or paste its contents. QRious shows the recipient and requested amount for a payment, or the exact mint address and available CoinGecko data for a token.

[Download the Android Devnet APK](https://github.com/dcablorh/qrious/releases/download/v0.3.0-hackathon/seeker-scan-pay-v0.3.0-debug.apk) · [View the release](https://github.com/dcablorh/qrious/releases/tag/v0.3.0-hackathon) · [Try the practice QR](docs/evidence/live-devnet-payment-qr.png)

## Why QRious matters

At a busy checkout counter, the QR sticker looks like part of the shop. But the sticker and the payment details it encodes are two different things. The [FTC has warned about scammers placing their own QR codes over legitimate ones](https://consumer.ftc.gov/consumer-alerts/2026/09/see-qr-code-parked-somewhere-dont-scan-ityet). The same habit that makes checkout quick can make it easy to skip checking who gets paid.

QRious gives you a moment to check. Compare the recipient and amount with what the merchant gave you. If you're looking up a token, start with its mint address rather than relying on a familiar name or symbol. If a detail doesn't match, stop and confirm with the merchant through a channel you trust.

QRious **shows what the code says**. It does not verify who placed the code, who controls the recipient address, or whether a token is safe. Missing evidence stays unknown. Scanning does not sign or send a transaction.

## Try it on Android

1. **Install the [v0.3.0 Devnet APK](https://github.com/dcablorh/qrious/releases/tag/v0.3.0-hackathon).** It is a debug build for testing; the on-screen branding in this APK may differ from the current source. Use a test device or emulator with a compatible test wallet. Devnet SOL has no cash value.
2. **Read a payment request.** Open the [practice QR](docs/evidence/live-devnet-payment-qr.png) on a second screen and scan it, or paste its Solana Pay contents. Check the recipient and the requested **0.001 SOL** before opening your wallet. This preview does not send money.
3. **Look up a real token.** Paste the Wrapped SOL mint, `So11111111111111111111111111111111111111112`. With the HTTPS market proxy available, check the lookup time, source attribution, and any fields marked unavailable.
4. **Test the wallet without paying.** Connect a compatible test wallet through Solana Mobile Wallet Adapter and choose **Sign test message**. Review the prompt yourself. A returned test-message signature is not a payment.

You can use the APK and practice QR without opening the web landing page. For recording, see the [demo walkthrough](docs/demo-script.md). The [unsigned Devnet intent JSON](docs/evidence/pay-intent-devnet.json) shows what the backend prepared, not a wallet signature or a settled payment. Wallet signing and submission screenshots still need to be captured on an Android device or emulator; the [capture checklist](docs/screenshots/README.md) is not proof that this has happened.

**APK SHA-256:** `f31b65e58736589755acc41adfa4d9135e34dd88e7776aa54f5d8ed6f865433c`

## Where the data comes from

**CoinGecko.** When you request a market lookup, the app sends a public token mint to an HTTPS proxy. The proxy combines CoinGecko's on-chain token data, token info, and price change. The app shows available price, reserves, trading volume, top-pool and token-risk signals such as mint or freeze authority and holder concentration. Live results are credited **Data by CoinGecko API**. The API key stays on the server, never in the APK. If the provider omits a field or the proxy is unavailable, QRious does not fill the gap with invented data.

**Solana.** Payment requests are decoded locally. For a supported native SOL payment on Devnet, the backend uses a recent blockhash to prepare an unsigned transfer. It uses Solana's [built-in System Program](https://solana.com/developers/docs/core/programs/builtin-programs), not a custom on-chain program. The wallet handles approval and signing on the device; the backend doesn't hold or use wallet keys. A returned transaction signature is not independent proof that a payment settled. SPL-token payments, swap-to-USDC settlement, and mainnet checkout are not supported by this demo.

## Run from source

Use **Node.js 22**, **JDK 21**, and **Android SDK 37** for the full build. The Android app is built with Kotlin and Jetpack Compose, not a WebView.

```sh
git clone https://github.com/dcablorh/qrious.git
cd qrious
npm ci
npm test
./gradlew :app:assembleDebug
./scripts/check-apk.sh
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. See the [Android build and release guide](docs/apk-release.md) for more.

To run the proxy locally:

```sh
cp backend/.env.example backend/.env
# Set COINGECKO_API_KEY in backend/.env for live token lookups. Do not commit it.
node --env-file=backend/.env backend/server.mjs
```

For phone testing, make the proxy available at an HTTPS origin you control, then enter that origin under **Configure market proxy**. Without a market key, you can still decode a QR locally, but you won't get live market results.

Built December 1–15 for the [Long Tail hackathon's Seeker Mobile Apps track](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/), starting from the [official Solana Mobile template](docs/official-template.md).
