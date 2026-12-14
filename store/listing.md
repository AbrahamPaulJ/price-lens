# Price Lens: Solana dApp Store listing (ready, not submitted)

Everything the listing needs, in one place, checked on 15 December 2026 against Solana Mobile's own pages
([listing page guidelines](https://docs.solanamobile.com/dapp-store/listing-page-guidelines),
[submit a new app](https://docs.solanamobile.com/dapp-store/submit-new-app),
[build and sign an APK](https://docs.solanamobile.com/dapp-store/build-and-sign-an-apk)).
**Not submitted:** submitting is public, and it needs the publisher's identity check and the publisher's own wallet.

| Field | Their rule | Ours |
|---|---|---|
| App name | at most 25 characters | Price Lens (10) |
| Package | must match the APK, cannot change later | `com.price_lens` |
| Short description | at most 50 characters | Point at a price. See it in crypto. Pay. (40) |
| Long description | no limit given | below |
| What's new | needed for every release | below |
| Icon | 512 x 512, no transparency | `icon-512.png` (512 x 512, no alpha) |
| Banner | 1200 x 600 | `banner-1200x600.png` (1200 x 600) |
| Previews | 4 to 8 pictures or videos, all the same size as the first, 9:16 or 16:9, 1080 px or more, each picture at most 3 MB | five in `shots/`, 1080 x 1920 PNG, each under 1 MB: a real screen of the 2.1.0 release build (Android emulator, Fake Wallet, devnet) in a drawn frame under a headline; `python store/frame.py` makes them from `shots.json` |
| APK | release build, release key, arm64-v8a, at most 2 GB, a key not used on Google Play | the signed APK from https://github.com/AbrahamPaulJ/price-lens/releases/latest (arm64, same key since v1.1.0, never on Google Play) |
| App website | public, about the app | https://price-lens.longtail-apps.workers.dev |
| Privacy policy | public link | https://price-lens.longtail-apps.workers.dev/privacy |
| Terms of use | public link | https://price-lens.longtail-apps.workers.dev/terms |
| Source | not asked for | https://github.com/AbrahamPaulJ/price-lens |
| Support email, contact email | needed | the publisher fills these in |
| Publisher | identity check (KYC) before an app can be added; a wallet kept only for publishing, with a little SOL | the publisher does this himself |

Their pages name no category field; if the portal asks for one: Finance. Review takes "typically 3-4 business days" by their own page.

The screens in the five previews are untouched screenshots of the release build on an emulator; the frame, the mint
ground and the headline are drawn. They show devnet play money.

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

## What's new (2.1.1)

Try a test payment and a sample menu straight from Home, with no money and no second screen. With a wallet connected,
see which of your coins covers a price. Clearer price and pay screens. 2.1.1 fixes a crash when opening the app again
with a wallet remembered.

## Why the app asks for each permission

- **Camera:** to read prices and payment QR codes. Frames are read on the phone by bundled models and never leave it.
- **Internet:** to get prices from the Price Lens server (which asks CoinGecko) and to talk to Solana.
- **Notifications (optional, asked only when you turn alerts on):** to tell you when a watched price has moved 5%. Checked about every 15 minutes in the background; no account, nothing sent but the price request.

## For the reviewer

The app starts on Solana's devnet with play money, so it can be tried without spending anything: on Home tap "Try a test payment", connect a
wallet and pay (the app sends an empty test wallet its test SOL, once an hour per wallet). The app holds no keys and no
funds: each payment is approved in the user's own wallet through Mobile Wallet Adapter.
