**2.0.1: photos of a code on a screen are read, and a new icon.**

- **Photo now reads a pay code photographed off a monitor.** On a real phone, 2.0.0 answered "No price or payment code was found" for a photo of a dense Solana Pay code on a monitor. The code was fine: at full size the screen's own dots (moire) drowned its squares. Now, when a photo shows no code at full size, Price Lens looks again at six smaller sizes with a second reader (ZXing, which the app already carried to draw its own codes), then once more with the first reader on two small copies, before it says there is none. The exact photo that failed is now a test.
- **The Pay button tells the truth.** When your wallet cannot cover a SOL payment and its fee, the button is off and reads "Not enough SOL to pay this". On devnet the free test SOL button sits under it; with real money a line says to add SOL and come back.
- **New icon.** A glowing lens with a price tag inside, in the app's own colours, with a one-colour version for themed icons. The test shop site has it as its tab icon.

Nothing else changed: how a payment is built, signed and confirmed is as in 2.0.0.

**Install (judges):** download `price-lens-v2.0.1.apk` below (signed, arm64, Android 8 or newer; SHA-256 beside it), install Solana Mobile's test wallet [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) if you have no devnet wallet, and open Price Lens (it starts on devnet: play money). Installs over 2.0.0 and earlier (same signing key; your payments list is kept). 63 app tests and 19 server tests pass.

Checked on an Android emulator (Dec 13): the photo that failed on the phone now opens the pay screen (Corner Cafe, 0.001 SOL), alone and as a part of a 12 megapixel picture; the new icon on the launcher. **Not yet checked on a phone: this fix itself, the outlines in the live camera, a wallet connecting and paying from the new screens, a notification arriving.**
