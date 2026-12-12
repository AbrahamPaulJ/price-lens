# Price Lens

**Point your phone at any price and see what it costs in the coins you hold. Then pay a person or a shop from your wallet.**

A coffee for A$6.50, a menu in Tokyo, a price tag in Paris: Price Lens reads the price with the camera, on the phone itself, and shows it in SOL, USDC, SKR or any coin in your wallet, at CoinGecko's live price in 44 currencies, with today's change.

**Paid for real, on a phone (Dec 12 2026):** 0.0035 SOL on Solana's main network, approved in Solflare and confirmed: [5aJLarA8…r4b9ntk](https://solscan.io/tx/5aJLarA8P5e21CYZqdSoCuLk86vRpTps9bvKkbdZ4yPBLriWyjoi3HUgQqHqCf4d2wpQ6RVGNdB7j9YXLr4b9ntk); and 1.5 test USDC on devnet: [7T9wyMo7…uaiVi1m](https://solscan.io/tx/7T9wyMo7sNByJB5dSJpNsxXqa5BNUe3KX6DoCaFxa26YusMzay6YLnsXGKtUtjA1mc6na8N6SGjBuYxiuaiVi1m?cluster=devnet). Both pay Corner Cafe, a demo shop wallet the Price Lens team holds.

## What you'll use it for this week (no shop needed)

- **"Is it worth spending my SOL on this?"** Point at any price, online or in a shop, and see it in each coin you hold, at today's price and today's move. Nobody needs to accept crypto for this.
- **Get paid back by a friend.** Type the amount you're owed in your own money and tap **Ask to be paid**: Price Lens shows a Solana Pay QR for exactly that amount in SOL, and your friend scans it with any Solana wallet.
- **Pay a person, not an address.** **Pay a .skr name** finds who owns a name like `alice.skr` and pays them, and before any payment Price Lens checks on Solana whether the person you're paying holds a Seeker Genesis Token.
- **And where a shop shows a Solana Pay code,** scan it and pay it in SOL or USDC, signed in your wallet through Seeker Connect. It keeps what you paid, in your own money.

It only makes sense on a phone: the camera reads the price, the wallet signs on the same device, and the code is shown to the person in front of you.

## What CoinGecko decides

Without CoinGecko, Price Lens can't show a price or make a real payment. Here CoinGecko's number is the money that leaves your wallet, so it must be fresh, in your money, and checked first. It decides:

- **How much SOL is sent.** For a price the camera read (or you typed), the SOL amount is that price divided by CoinGecko's SOL price in the same money, held for one minute and sent to the lamport. Prices older than 90 seconds are fetched again first.
- **Whether a coin is really USDC.** A code that asks for a token names its address. Price Lens asks CoinGecko's onchain data what that address is, then checks it is the exact Solana address CoinGecko lists for USD Coin. A look-alike stops the payment: "This coin is called USDC-SOL, but it is not the USD Coin CoinGecko lists (EPjF…Dt1v). It may be a copy. Price Lens won't pay it. Nothing was sent."
- **Whether a real payment is allowed:** up to US$50, checked at CoinGecko's US dollar price.
- **Which coins you see first:** the coins your connected wallet holds, read from CoinGecko's onchain wallet balances (coins CoinGecko can price and worth US$1 or more, up to 12), then SOL and USDC.
- **Spend or hold.** Under each coin: USD Coin says "Holds its value: a digital dollar"; a coin that moved 8% or more in the last 24 hours, in your money, gives that move and warns "this amount may be worth more or less tomorrow".
- **Limits:** the SOL amount is CoinGecko's price, not an exchange quote; a code that names its own amount is paid that amount. The spend-or-hold line looks back 24 hours: it says what moved, not what will.

| Point at a price | See what it's worth | Pay a code | What you paid |
|---|---|---|---|
| ![The camera reads a cafe menu](docs/shot1-camera.png) | ![$6.50 is 0.0751 SOL or 4.28 USDC](docs/shot2-worth.png) | ![Paying Corner Cafe 0.02 SOL](docs/shot3-confirm.png) | ![The payment in Australian dollars](docs/shot4-paid.png) |

Screenshots from a Samsung Galaxy S25 Ultra on 5 December 2026, release build, pointed at our test card (`research/testcard.html`: a cafe menu and a devnet Solana Pay code).

## Try it in two minutes

1. Install [the APK from the latest release](https://github.com/AbrahamPaulJ/price-lens/releases/latest) (1.3.2 or newer; signed, arm64, Android 8 or newer; SHA-256 beside it), and Solana Mobile's test wallet [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) (`fakewallet-v1-release.apk`) if you don't have a devnet wallet.
2. Open Price Lens and allow the camera. Point it at a price, or tap **Type** and enter one.
3. Tap the price: you see it in SOL, USDC, SKR, BTC, ETH, BONK and JUP, with today's change.
4. Tap **Connect wallet**, then **Pay a code** and scan a Solana Pay QR (or open any `solana:` link). If your test wallet is empty, tap **Get test SOL**: Price Lens's own tap sends 0.05 devnet SOL.
5. Tap **Pay with your wallet** and approve. The payment shows in **Paid**, in your money, with a link to Solscan.

Price Lens starts on **devnet**: play money, nothing real is spent. To try it without a shop, open `research/testcard.html` on a computer and point the phone at it.

## Paying with real SOL

Tap **Devnet** in the top bar and choose **Use real SOL** to pay on Solana's main network. Real money gets safeguards:

- **The price is held for one minute.** The pay screen shows exactly how much will be sent and counts down; after a minute you must look at a new price before paying. What you see is what is sent, to the lamport.
- **Up to US$50 a payment** while Price Lens is new, checked at CoinGecko's price.
- **Your balance is checked first:** if the wallet can't cover the payment and Solana's base fee, the wallet is never asked.
- **A red "Real money" banner** on every pay screen, the full address you're paying, Solana's base network fee (0.000005 SOL; a wallet can add a priority fee, and Solflare's real payment paid 0.000047 SOL), the shop's note, and whether the payee holds a Seeker Genesis Token.
- **Your wallet shows the payment and asks you to approve it,** then Price Lens waits for Solana to confirm before calling it paid.
- **Shops can find your payment:** the Solana Pay `reference` keys ride on the transfer and the `memo` goes before it, as Solana Pay asks.

## Paying a code that asks for USDC

- **Only USDC, and only the real one:** on the main network the CoinGecko check above; on devnet, where CoinGecko has no data, Price Lens's own list (Circle's test USDC `4zMM…ncDU`), and the pay screen says which decided. A main-network code on devnet, or the reverse, is refused.
- **Then Solana itself is asked:** the coin must belong to the classic token program and have the decimals the check expects; the amount must fit them exactly; your wallet must hold the USDC and the SOL for the fee; and the shop must already have a USDC account.
- **The transfer is `transfer_checked`,** built on the phone, byte for byte what `@solana/spl-token` builds (`research/token-check.mjs`), so the token program refuses it if the decimals are wrong.

## Tested on a real phone

- **A real SOL payment, approved in Solflare:** 0.0035 SOL for a "Flat white", memo "Price Lens demo", confirmed by Solana (link above).
- **A USDC payment on devnet** through Fake Wallet: 1.5 test USDC, memo "Order 43"; the shop's USDC went up by exactly 1.5. On the same phone the look-alike "USDC-SOL", a Bonk code and a real-USDC code on devnet were all refused before any wallet was asked.
- **Wallets tried:** Solflare and Fake Wallet sign and send. Phantom (an email-login account, version 26.45.0) received the request but never showed its approval sheet, so nothing was sent. Solflare at first blocked the payment as "Scam site detected" because of the server's workers.dev address, so since 1.3.2 the app introduces itself to wallets with its GitHub page. Fake Wallet now marks it as unverified, because github.com serves no asset links; a domain of our own would fix that.
- Reads $6.50, A$ 5.20, €12,90, ¥1,200 and Rs 60 off the test card through the camera, and nothing else in view. A price shows only once three frames agree and it sits in the aiming box: early versions misread blurry text as prices that were not on the card.
- With real SOL on, refuses before the wallet is asked: too little SOL ("Your wallet has 0 SOL… Nothing was sent.") and a payment over the US$50 limit.
- Looks up a real .skr name on the phone and shows its owner's Seeker Genesis Token number.
- Unit tests: price reading in nine formats, Solana Pay codes (exact amounts, references, memos, broken codes refused), the SOL and USDC transfers byte for byte against @solana/web3.js and @solana/spl-token, the .skr account address, and the coin check against a stand-in server (real USD Coin, look-alike, unknown coin, CoinGecko down, wrong decimals).
- Server: [health](https://price-lens.longtail-apps.workers.dev/api/health), [privacy](https://price-lens.longtail-apps.workers.dev/privacy).

## How CoinGecko API is used

Prices are the product. The app never talks to CoinGecko directly: a small server holds the key, so no key ships in the APK.

| Endpoint | Used for |
|---|---|
| `/simple/price` with 44 `vs_currencies` and 24-hour change | What one coin costs in your money; the exact SOL a payment sends and the US$50 check; today's move behind the spend-or-hold line |
| `/onchain/networks/solana/tokens/{address}`, then `/coins/{id}` | Which coin a payment code asks for, and whether it is the USD Coin CoinGecko lists or a copy |
| `/onchain/wallets/{address}/balances` | The coins in a connected wallet, so a price shows in what you actually hold |
| `/coins/markets`, `/search` | Coin names and symbols; adding any coin |

## How Solana is used

- **Seeker Connect** (Mobile Wallet Adapter) to connect, and to sign and send payments.
- **Seeker names and Genesis Tokens,** read from mainnet: .skr name accounts (AllDomains), the wallet's primary name, and Token-2022 mints in the Seeker Genesis Token group, following `@solana-mobile/skr-domain` and `@solana-mobile/skr-genesis-token` (`Seeker.kt`; the .skr account address is checked in the tests).
- **Solana Pay:** reads `solana:` codes and links (SOL and `spl-token` USDC), and makes them.
- **Transfers built on the phone,** with a shop's references and memo (`Pay.kt`, `research/reference-check.mjs`); **payments confirmed** by polling the signature until Solana confirms it.
- **A devnet tap,** so anyone can try paying: the server signs a 0.05 SOL gift and the phone sends it.

## Build it

- App: `price-lens/`, Kotlin and Jetpack Compose, from Solana Mobile's `kotlin-compose-minimal` template. `./gradlew assembleDebug`, tests with `./gradlew testDebugUnitTest`.
- Server: `server/`, a Cloudflare Worker. `npm run dev` with a CoinGecko Pro API key as `COINGECKO_API_KEY` in `.env` (see `.env.example`). Debug builds talk to it through `adb reverse tcp:8793 tcp:8793`.

Built with help from Claude Code. [Powered by Coingecko API](https://www.coingecko.com/en/api). Prices are CoinGecko's; conversions and labels are worked out by Price Lens. Not financial advice.
