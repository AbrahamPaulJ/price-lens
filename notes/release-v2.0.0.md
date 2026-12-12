**2.0.0: a real app around the camera.** 

Price Lens used to open straight into a camera with a row of pills on top. It now opens on a home screen, and every screen is new.

- **Home.** One SOL in your currency (or your wallet once connected), the scan button, live prices from CoinGecko, the prices you watch, your open split and your recent activity. First time? Three example prices to tap, no camera needed.
- **One camera for everything.** It looks for prices and Solana Pay codes at the same time. Each price it reads is outlined and listed; a pay code gets a card with Review. Nothing opens until you tap. Before, codes were only read after tapping "Pay a code".
- **Photos are read for QR codes too.** Pick or share a picture: you get its pay code and every price in it.
- **Watch a price.** Save a price and see whether it has become cheaper or dearer for someone holding SOL, at CoinGecko's price then and now. Optional alerts when it moves 5% (checked about every 15 minutes; Android may delay them).
- **Receipts.** After paying you get a receipt. Open any earlier payment under Activity and Price Lens asks Solana, there and then, where it stands and what fee it paid.
- **Pay screen:** what was checked, line by line, the price hold as a bar, the Pay button always in reach. It says whether your wallet covers the payment, and what the same payment would have cost in SOL a month ago.
- **A month of SOL, with your own moments on it.** Activity, receipts and the pay screen draw CoinGecko's last 30 days of SOL in your currency and mark when you paid, looked at a price or started watching one. A receipt also says what SOL was worth when you paid and what it is worth now.
- **Coin logos** from CoinGecko, fetched once per coin through the Price Lens server and kept on the phone.
- **Settings** replaces the top row of pills: currency, coins, devnet or real money, alerts. Disconnecting a wallet asks first.
- New look: dark ground, a cream price tag for the number that matters, Space Grotesk and Inter (bundled, SIL OFL).

Unchanged: how a payment is built, signed and confirmed; the CoinGecko check on USDC; the US$50 cap on real payments; devnet by default.

**Install (judges):** download `price-lens-v2.0.0.apk` below (signed, arm64, Android 8 or newer; SHA-256 beside it), install Solana Mobile's test wallet [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) if you have no devnet wallet, and open Price Lens (it starts on devnet: play money). Installs over 1.4.1 and earlier (same signing key; your payments list is kept). 57 app tests and 19 server tests pass.

Checked on an Android emulator (Dec 13): every screen, a photo of the test card, the pay screen from a link, a split's codes, the receipt of the Dec 12 real payment. **Not yet checked on a phone: the outlines in the live camera, a wallet connecting and paying from the new screens, a notification arriving.**
