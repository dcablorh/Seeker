# Seeker Scan & Pay — official-template candidate

An independent native Kotlin/Jetpack Compose entry for Long Tail's **Seeker Mobile Apps** track. [Official template provenance](docs/official-template.md).

## Fieldkit redesign

The native app uses graphite and lime, a camera-first capture surface, an explicit clipboard action, and dedicated read-only preview, market data, and wallet sections. Status cards show actual QR decoding, proxy lookup, or SDK work. The app provides paste/manual and offline-example recovery without requiring a wallet. No quotes, transfers, or approvals are implied by the preview.

Feedback uses a 180 ms fade and at most 4 dp of movement over 240 ms. Android's disabled-animations setting removes the entrance movement and spinner; status and recovery text are always present. The theming and behavior are implemented in Compose; no external design service or credentials are needed.

## The flow

1. Take a QR photo, paste a mint/transfer request from the clipboard, or type one in. Pasting only stages it for review. The phone decodes the photo locally and deletes its temporary copy. Scan results never open a URL or wallet.
2. Inspect the amount, token mint and recipient from the request. Those are declarations, not merchant verification. The offline examples show labeled fixture values.
3. Configure a team-controlled HTTPS data proxy to look up a mint using CoinGecko. Only the public mint is sent; not the photo, label, address, or API key.
4. Select **Go to wallet test** at the top to reach wallet controls without scrolling through the inspection results. The **Wallet connection test** uses the template's Seeker Connect MWA adapter to connect to **devnet** and request a signature on a human-readable no-payment challenge. Use an empty Fake Wallet/test wallet. The app does not construct, sign, or send transactions and does not request an airdrop.

## Build

Install JDK 21 and the official Android API 37 SDK in Android Studio. Set your standard Android SDK environment variable and run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./scripts/check-apk.sh
npm test
ZXING_JAR=/path/to/core-3.5.4.jar ./scripts/test-qr.sh
```

For an optional launch-only instrumentation smoke, install the official Fake Wallet on a disposable emulator as the only compatible wallet. Run the instrumented test named `opensOnlyDisposableFakeWalletWithoutAuthorization` with the runner argument `fakeWalletSmoke=true`. It does not approve authorization or sign.

Native debug APK: `app/build/outputs/apk/debug/app-debug.apk`; debug signing is for local verification. `./gradlew :app:connectedDebugAndroidTest` checks the labeled offline sample on a running emulator/device.

## Test wallet (no funds)

Follow the [official Solana Mobile tooling guide](https://github.com/solana-mobile/solana-mobile-skills/tree/main/skills/solana-mobile). Start a disposable Android emulator with no personal accounts, install the debug APK and the official test wallet with `npx solana-mobile@0.6.0 device install fakewallet`. Open this app, select **Go to wallet test**, forget any prior local authorization, connect only the test wallet, approve the devnet connection, and select **Sign test message**. Review the message in the wallet before approval. A signature is not a transfer receipt. Also test rejecting connect/sign and retrying.

Default wallet identity points at reserved `https://seeker-scan-pay.example`; it is never represented as verified. For a real team-controlled test/production build, add `-PseekerIdentityOrigin=https://your-own-domain` and set up the matching Digital Asset Links per Solana Mobile’s official documentation. Never reuse another app’s identity.

## CoinGecko (server only)

Run the Node 20+ proxy using `npm run serve`. Set `COINGECKO_API_KEY` on the server only, from the Analyst account, and put the proxy behind HTTPS before entering its origin in the app. See `backend/.env.example`. The server requests [token data by address](https://docs.coingecko.com/reference/token-data-contract-address), confirms the exact mint, preserves decimal precision and credits CoinGecko in the live card. Missing values remain unavailable. No keys belong in the client or source archive.

## Pending proof / release

Wallet and camera device behavior, an actual Analyst-backed HTTPS look-up, submission video and public release metadata need end-to-end confirmation. No NFC, settlement, or submission action is included in this Android candidate. See [official track requirements](https://superteam.fun/earn/listing/long-tail-seeker-mobile-apps-with-coingecko-data/).
