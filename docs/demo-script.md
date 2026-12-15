# QRious · Android demo recording

The goal is to show what a payment code asks for, then prove the installed app can connect to a test wallet and sign **a message, not a payment**.

## Prepare the device

- Install the [released v0.4.3 Devnet APK](https://github.com/dcablorh/qrious/releases/download/v0.4.3-hackathon/qrious-v0.4.3-debug.apk) on a test Android device or emulator. Use a compatible test wallet, such as [Solana Mobile Fake Wallet v1](https://github.com/solana-mobile/mobile-wallet-adapter/releases/download/%40solana-mobile%2Fwallet-adapter-mobile%402.3.0/fakewallet-v1-release.apk). Use a throwaway Devnet wallet, not a personal wallet.
- Record from the released APK. The [existing emulator stills](screenshots/README.md) include a wallet prompt with the older app identity. Keep them as earlier evidence rather than presenting them as an exact v0.4.3 recording. Show the actual wallet prompt and its verification status. No wallet verification is implied by a returned message signature.
- Open the [practice QR](evidence/live-devnet-payment-qr.png) on a second screen, or paste the request contents from the [practice intent record](evidence/pay-intent-devnet.json). For market lookup, use **More tools → Look up SKR**.
- Check that the recorder captures the wallet approval sheet and does not expose account setup or recovery details. Record narration or add it after capturing.

## One-minute judging cut

| Time | Show on the actual device | Say |
|---|---|---|
| 0:00–0:08 | Open QRious on Android. | “A QR sticker tells you where to point your camera, not who gets paid.” |
| 0:08–0:22 | Scan the practice code. Show recipient, requested **0.001 SOL**, and Devnet. | “Here are the details the code actually contains. Nothing has been signed.” |
| 0:22–0:36 | Look up SKR. Show a real returned quote, timestamp, and **Data by CoinGecko API**. | “This is market context for the exact mint, not a guarantee the token is safe.” |
| 0:36–0:58 | Open wallet test. Choose **Connect**, approve **Authorize** in the wallet, then choose **Sign test message**. Show the wallet prompt and, if returned, the signature result. | “The wallet signs a Devnet test message. No payment is sent.” |
| 0:58–1:05 | Hold on the result and show the release tag. | “This is the v0.4.3 Android build linked in the README.” |

Capture two to four stills from the same run: decoded request, live CoinGecko result, wallet approval, and signed-message result. Use the [screenshot folder](screenshots/) for real device captures only. If lookup, connection, or signing fails, show the actual error rather than inserting a mock result.

## Optional: show a Devnet payment separately

Only if needed, demonstrate the flow from unsigned SOL intent to wallet approval on the test network. The [archived unsigned response](evidence/pay-intent-devnet.json) is an example of what the backend prepared, not proof that a transfer was signed or settled. Report settlement only if verified independently. The one-minute flow above does not require a payment, test funds, or the web landing page.
