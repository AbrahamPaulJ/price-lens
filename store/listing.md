# Price Lens: Solana dApp Store listing (draft, not submitted)

Everything the listing needs, in one place. **Not submitted:** publishing is public and needs the publisher's own mainnet wallet,
so it waits for Abraham. Images: `python store/make_icon.py write` draws the icon (and the app's own icon files); `python store/make_assets.py` draws the banner.

| Field | Value |
|---|---|
| App name | Price Lens |
| Package | `com.price_lens` |
| APK | the release-signed APK from https://github.com/AbrahamPaulJ/price-lens/releases/latest (same signing key since v1.1.0; SHA-256 beside it) |
| Category | Finance |
| Short description | Point at a price. See it in crypto. Pay. |
| Icon | `icon-512.png` (512 x 512) |
| Banner | `banner-1200x600.png` (1200 x 600) |
| Screenshots | 2.0.0, to take from the release build on a phone (the emulator shots in `docs/v2/` are a debug build): home, the camera outlining prices and a pay code, the price screen, the pay screen with its checks, a receipt |
| Privacy policy | https://price-lens.longtail-apps.workers.dev/privacy |
| Source | https://github.com/AbrahamPaulJ/price-lens |
| Publisher, contact, publisher wallet | Abraham to fill in |

## Long description

Point your phone at any price and see what it costs in the coins you hold. Then pay a person or a shop from your wallet.

A coffee for A$6.50, a menu in Tokyo, a price tag in Paris: Price Lens reads the price with the camera, on the phone itself, and
shows it in SOL, USDC, SKR or any coin in your wallet, at CoinGecko's live price in 44 currencies.

- Ask to be paid: a Solana Pay QR for exactly the amount you're owed, in SOL.
- Pay a .skr name, and see whether the person you're paying holds a Seeker Genesis Token.
- Pay a shop's Solana Pay code in SOL or USDC. USDC is paid only when CoinGecko confirms it is the real USD Coin; look-alikes are refused.
- Split a bill: one pay code per person, ticked off as each share arrives.
- Watch a price: see whether it got cheaper or dearer for someone holding SOL, with optional alerts when it moves 5%.
- Receipts: open any earlier payment and the app asks Solana where it stands, and shows what the coin was worth then and now.
- Starts on devnet (play money). Real SOL is opt-in, up to US$50 a payment, with the price held for one minute and your wallet asking you to approve each payment.

Prices: Powered by Coingecko API. Not financial advice.

## Why the app asks for each permission

- **Camera:** to read prices and payment QR codes. Frames are read on the phone by bundled models and never leave it.
- **Internet:** to get prices from the Price Lens server (which asks CoinGecko) and to talk to Solana.
- **Notifications (optional, asked only when you turn alerts on):** to tell you when a watched price has moved 5%. Checked about every 15 minutes in the background; no account, nothing sent but the price request.
