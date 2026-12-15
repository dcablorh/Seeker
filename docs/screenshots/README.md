# Screenshots

Captured with `adb exec-out screencap` on 14 Dec 2026 from an Android 11 (API 30) emulator running the debug APK and the Solana Mobile Fake Wallet. Nothing here is a mockup.

| File | What it shows |
| --- | --- |
| 01-wallet-authorize.png | Fake Wallet authorization prompt opened by QRious over Mobile Wallet Adapter |
| 02-connected-seeker-signals.png | Connected Devnet account AHEh…hZCg and the Seeker Genesis Token / SKR check |
| 03-wallet-sign-message.png | Wallet prompt for the test message |
| 04-signed-message.png | QRious showing the returned message signature |
| 05-transfer-preview.png | Transfer preview for a 0.001 SOL Devnet request before the wallet opens |
| 06-wallet-transaction-review.png | Fake Wallet transaction review screen |
| 07-devnet-receipt.png | Devnet receipt with the wallet-returned signature 4LyzFNgL…GkkSMzN ([Solscan](https://solscan.io/tx/4LyzFNgLpmR7jYTn8f3BSGStjnKnFd4cBk54JsJWhPeFzA9emUb1598fBycH58xVtRgK6BoTbyzySgv71GkkSMzN?cluster=devnet)) |
| 08-market-skr.png | SKR market card with CoinGecko data and attribution |

The real-phone Phantom connect check for v0.4.3 is in [docs/evidence](../evidence/phantom-real-phone-connect.jpg); the emulator captures above come from earlier v0.4.x builds.

Screens 06 and 07 come from different runs. On this emulator the payments in 07 used a test build of Fake Wallet that signs and submits as soon as the request arrives (see "Scope and limitations" and "Evidence" in the main README).
