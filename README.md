# Price Lens

**Point your phone at any price and see what it costs in the coins you hold. Then pay a person or a shop from your wallet.**

For anyone who holds SOL or USDC but sees prices in dollars, euros or yen: a coffee for A$6.50, a menu in Tokyo, a price tag in Paris. Price Lens reads the price with the camera, on the phone itself, and shows it in SOL, USDC, SKR or any coin in your wallet, at CoinGecko's live price in 44 currencies, with today's change.

**Paid from a phone (Dec 12 2026):** 0.0035 real SOL on Solana's main network, approved in Solflare and confirmed: [5aJLarA8…r4b9ntk](https://solscan.io/tx/5aJLarA8P5e21CYZqdSoCuLk86vRpTps9bvKkbdZ4yPBLriWyjoi3HUgQqHqCf4d2wpQ6RVGNdB7j9YXLr4b9ntk); and 1.5 test USDC on devnet: [7T9wyMo7…uaiVi1m](https://solscan.io/tx/7T9wyMo7sNByJB5dSJpNsxXqa5BNUe3KX6DoCaFxa26YusMzay6YLnsXGKtUtjA1mc6na8N6SGjBuYxiuaiVi1m?cluster=devnet). Both pay Corner Cafe, a demo shop wallet the Price Lens team holds.

- **[Download the signed APK](https://github.com/AbrahamPaulJ/price-lens/releases/latest)** (2.1.1, 31 MB, arm64, Android 8 or newer, SHA-256 beside it)
- **Demo video (2:31):** https://www.youtube.com/watch?v=1RoMdWvSHnE
- [The test shop on the web](https://price-lens.longtail-apps.workers.dev)
- [Tests](#what-was-checked-and-on-what) [![tests](https://github.com/AbrahamPaulJ/price-lens/actions/workflows/ci.yml/badge.svg)](https://github.com/AbrahamPaulJ/price-lens/actions/workflows/ci.yml)
- [MIT licence](LICENSE)

## For judges: two minutes, no money, no second screen

Price Lens starts on **devnet**: play money, nothing real is spent.

| Step | What you do | What you should see |
|---|---|---|
| 1 | Install the APK. No devnet wallet? Install Solana Mobile's [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) (`fakewallet-v1-release.apk`) too | A welcome screen once (check your currency, tap **Start**), then Home with a card: "New here? Try it with no money" |
| 2 | Tap **Try a sample menu** | A picture of our test card goes through the same reader as **Photo**: its prices, each in SOL, and its pay code |
| 3 | Tap **Try a test payment**, then **Connect a wallet** | The pay screen for Corner Cafe, each check on its own line. A wallet with too little test SOL is sent 0.05 by Price Lens itself (the tap gives once an hour per wallet) |
| 4 | Tap **Pay** and approve in your wallet | A receipt with a Solscan link. Ours, 2.1.1 on an emulator with Fake Wallet: [TDmwGU7M…n4wmGtN7](https://solscan.io/tx/TDmwGU7MqrzWSQvTA2zNGPG7MhgWaC4myXAKySytorMKNJC1m4v8Q9HydHEpGi96iYQTcoN7ZHKsu5an4wmGtN7?cluster=devnet), and [the whole path in one uncut take](research/v211-2026-12-15/v211-judge-path-and-restarts-uncut.mp4) (2 min 27 s, with two restarts of the app at the end) |
| 5 | Optional, with a laptop: open [the test shop](https://price-lens.longtail-apps.workers.dev), tap **Scan a price or a pay code** and point at its code and menu | The live camera lists the menu's prices and shows a card for Corner Cafe with **Review**; after you pay, the page turns to **Paid** |

After your first payment the card leaves Home; both buttons are always in Settings, under "Try it with no money".

Fake Wallet shows "Verification failed" for Price Lens, which names its GitHub address: that is expected, and [Honest limits](#honest-limits) says why. Wallets tried: Solflare (version 1.3, on a real phone) and Fake Wallet (2.1.1, on an emulator) sign and send; Phantom's email-login build (1.3) never showed its approval sheet.

| Live | A sample or a demo, and labelled as one |
|---|---|
| Every price, chart and coin logo (CoinGecko, through our server). Your wallet's coins. Every payment, its receipt and its fee (Solana) | Corner Cafe (a demo shop wallet the team holds). Devnet money. The sample menu (a picture of our own test card, not a real cafe). The example prices on Home are prices we typed in; what they cost in SOL is live |

## What you'll use it for this week (no shop needed)

- **Split the bill.** Point at the total (or type it), pick how many people and SOL or USDC: each friend gets their own Solana Pay code for an exact share (the shares add up to the total to the lamport), paying your wallet. Price Lens ticks each share off when a confirmed payment pays it in full, with who paid.
- **"Is it worth spending my SOL on this?"** Point at any price, online or in a shop, and see it in each coin you hold, with its 7-day and 30-day move and what the same price cost in SOL a month ago. Nobody needs to accept crypto for this.
- **Watch a price.** Saving for a flight or a pair of headphones? Tap **Watch** on its price: Price Lens keeps what it cost in SOL that day and shows on Home whether it has become cheaper or dearer for someone holding SOL, at CoinGecko's price then and now. Turn alerts on and it tells you when that moves 5% (checked about every 15 minutes).
- **Get paid back by a friend.** Tap **Get paid** and type the amount you're owed in your own money: Price Lens shows a Solana Pay QR for exactly that amount in SOL, and your friend scans it with any Solana wallet.
- **Pay a person, not an address:** **Pay a .skr name** pays whoever owns `alice.skr`, and shows whether they hold a Seeker Genesis Token.
- **Where a shop shows a Solana Pay code,** pay it in SOL or USDC through Seeker Connect. It keeps what you paid, in your money.

It only makes sense on a phone: the camera reads the price, the wallet signs on the same device, and the code is shown to the person in front of you.

## What leaves your phone

- **Camera frames never do:** prices and QR codes are read on the phone by bundled models (`Lens.kt`), offline.
- **The server sees** which coins and currency to price, token addresses to check (a code's coin, your wallet's coins for pool data), and your public wallet address for balances (cached for two minutes). Your SOL balance, payments and split checks go straight to Solana's public servers. **Get test SOL**, or opening a devnet payment your wallet cannot cover, sends your address to the server's devnet tap (kept up to an hour). It holds the CoinGecko key; the APK has none.
- **Kept on the phone only:** your payments, the prices you looked at and the prices you watch.
- Coin logos are CoinGecko's, fetched once per coin through the Price Lens server and kept on the phone; a coin without one shows its letters.
- No account and no analytics of our own. It asks for the camera when you first scan, and for notifications only if you turn alerts on. Google's ML Kit, which reads the camera on the phone, may send Google usage statistics (never images). [Privacy](https://price-lens.longtail-apps.workers.dev/privacy).

## What CoinGecko decides

CoinGecko's number is the money that leaves your wallet. It decides:

- **How much SOL is sent:** the price divided by CoinGecko's SOL price in the same money (re-fetched when over 90 seconds old), held for one minute, sent to the lamport.
- **Whether a coin is really USDC.** A code that asks for a token names its address. Price Lens asks CoinGecko's onchain data what that address is, then checks it is the exact Solana address CoinGecko lists for USD Coin. A look-alike stops the payment: "This coin is called USDC-SOL, but it is not the USD Coin CoinGecko lists (EPjF…Dt1v)… Nothing was sent."
- **Which coins you see:** SOL and USDC, then your wallet's own coins, from CoinGecko's onchain wallet balances (worth US$1 or more, up to 12), then SKR.
- **Which of your coins covers it.** With a wallet connected, each coin you hold says "Covers it" or "Short by" how much, and the list is ordered by CoinGecko's data: coins that cover the price first; a small coin (market cap under US$50M, or none listed) after the others; then the coin that moved least in 30 days, a digital dollar counting as no move; among coins that fall short, the one that covers most of the price first. One line says why the first coin is first. On devnet only test SOL and test USDC are counted, because CoinGecko has no devnet data.
- **A month, not a day.** Under the price: "Nov 15: 0.0925 SOL · today: 0.114 SOL" and "23% dearer in SOL than on Nov 15", from CoinGecko's 30-day SOL chart in your money, with a tiny chart; under each coin except USDC its 7-day and 30-day change, and a 7-day line.
- **Small coins you hold:** how much money their top pool holds, from CoinGecko's onchain data ("selling much of it would move the price").
- **Spend or hold.** Under each coin: USD Coin says "Holds its value: a digital dollar"; a coin that moved 8% or more in the last 24 hours, in your money, gives that move and warns "this amount may be worth more or less tomorrow".

| Home, first launch | The camera reads a menu | A price in your coins | The pay screen | The receipt |
|---|---|---|---|---|
| ![Home on first launch: one SOL in your money, scan, and the card "New here? Try it with no money"](docs/v21/1-home.png) | ![The camera on a menu: three prices outlined and shown in SOL, and the pay code found: Corner Cafe, 0.001 SOL, Review](docs/v21/2-camera.png) | ![$2.50 is 0.0439 SOL, 23% dearer in SOL than on Nov 15; your test SOL covers it, your test USDC is short](docs/v21/7-price.png) | ![Paying Corner Cafe 0.001 SOL: each check on its own line](docs/v21/4-pay-covered.png) | ![Paid: Solana confirmed it in 2 s, with the Solscan link](docs/v21/5-receipt.png) |

Screenshots: version 2.1.1, the release build, on an Android emulator with Solana Mobile's Fake Wallet, 15 December 2026; live CoinGecko prices; devnet play money. The camera is the emulator's virtual camera, looking at our menu poster with the test shop's pay code. The payment in the last two is the devnet payment linked above.

## A longer walk through the app

1. Install [the APK from the latest release](https://github.com/AbrahamPaulJ/price-lens/releases/latest) (2.1.1 or newer; signed, arm64, Android 8 or newer; SHA-256 beside it), and Solana Mobile's test wallet [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) (`fakewallet-v1-release.apk`) if you don't have a devnet wallet.
2. Open Price Lens. The first time, a welcome screen asks you to check your currency: tap **Start**. On Home, tap one of the example prices (a coffee in your own money, a pizza in euros, ramen in yen), or **Type** and enter one: you see it in SOL, USDC and SKR (and BTC, ETH, BONK and JUP under "more coins"), with today's change, the week and the month.
3. Tap **Scan a price or a pay code** and allow the camera. One camera looks for both: each price it reads is outlined and listed, and a Solana Pay code gets a card with **Review**. Nothing opens until you tap. **Photo** reads a picture from your gallery the same way.
4. Tap **Connect a wallet**, then scan a Solana Pay QR and tap **Review** (a `solana:` link opens the pay screen directly). If your test wallet holds too little for the payment, Price Lens's own tap sends it 0.05 devnet SOL by itself (the app asks once per wallet each time it runs; the tap gives once an hour per wallet); **Get test SOL** is still there to ask again.
5. Tap **Pay** and approve in your wallet. You get a receipt, and the payment is kept under **Activity**, in your money; tap it later and Price Lens asks Solana where the payment stands.

Price Lens starts on **devnet**: play money, nothing real is spent. **No shop? Open [price-lens.longtail-apps.workers.dev](https://price-lens.longtail-apps.workers.dev) on a laptop:** its Corner Cafe test code is fresh for each visit, and the page turns to **Paid** when your phone pays it.

## Paying with real SOL

In **Settings** (the gear on Home), under Network, choose **Real money**. Safeguards: the price is held for one minute and sent to the lamport; up to US$50 a payment at CoinGecko's price; your balance and Solana's base fee are checked before the wallet is asked; a red "Real money" banner with the full address, the base fee (a wallet can add a priority fee: Solflare's real payment paid 0.000047 SOL), the shop's note and whether the payee holds a Seeker Genesis Token. Your wallet asks you to approve, and Price Lens waits for Solana to confirm.

## Paying a code that asks for USDC

Only the real USDC: on the main network the CoinGecko check above; on devnet Circle's test USDC (`4zMM…ncDU`). Solana is then asked about the token's program and decimals, your balances and the shop's USDC account; the transfer is `transfer_checked`, byte for byte what `@solana/spl-token` builds.

## What was checked, and on what

Each line says where it was seen: a real phone (Galaxy S25 Ultra), an Android emulator, or a unit test.

- **Split the bill** (1.4.0, devnet): a A$45 bill split 3 ways; a friend's test wallet paid the two friends' shares ([55Nzpp9L…wxkFz](https://solscan.io/tx/55Nzpp9L2yTMnyWtNdxPgTPz5xuHqcmaXK2fnauqA6st6dNGKWzk6Xz7DphyGvKgc81fqi5ykBVquqUjhL4wxkFz?cluster=devnet), [4DdpRn1s…o2eqAb](https://solscan.io/tx/4DdpRn1swkJ21T82atepgZAqwoP6rvVzEHU9w9iynSecGJ7tZe5Aq1mxEKi8WAcmcsqnKmtYPUxrMGkuWqo2eqAb?cluster=devnet)) and Price Lens ticked both off.
- **The website's test shop:** the phone paid its code with Fake Wallet and the page turned to Paid ([PgnuLxh2…VCzHTL](https://solscan.io/tx/PgnuLxh2s5DQXfGxe5amEa6ZQ3h2Fx7o9PB3LX65ahyLr8FB52v78GZXKsLkev5Y71BwHAfezWEcvddMQVCzHTL?cluster=devnet)).
- **Payments from the phone:** the real 0.0035 SOL and the devnet USDC above. On the same phone, the look-alike "USDC-SOL", a Bonk code and a real-USDC code on devnet were refused before any wallet was asked.
- Reads $6.50, A$ 5.20, €12,90, ¥1,200 and Rs 60 off the test card, only once three frames agree inside the aiming box.
- With real SOL on, refuses too little SOL and a payment over US$50 before the wallet is asked.
- **2.1.1 (Dec 15 2026), on an Android emulator with Fake Wallet, the release build:** from first launch to a confirmed devnet payment and its receipt, then the app closed and opened again twice, in one uncut take ([video](research/v211-2026-12-15/v211-judge-path-and-restarts-uncut.mp4), payment [TDmwGU7M…n4wmGtN7](https://solscan.io/tx/TDmwGU7MqrzWSQvTA2zNGPG7MhgWaC4myXAKySytorMKNJC1m4v8Q9HydHEpGi96iYQTcoN7ZHKsu5an4wmGtN7?cluster=devnet)). A new, empty wallet connected from **Try a test payment**, was sent its 0.05 test SOL by Price Lens itself, paid Corner Cafe 0.001 SOL, and the receipt said "Solana confirmed it in 2 s". After each restart Home came back with the wallet, its balance and the payment. The camera was run there as well, on the emulator's virtual camera looking at our menu poster: it outlined three of the four prices, found the pay code, and the payment made from **Review** confirmed in 3 s ([4WWfP2gK…WTmhhVJ](https://solscan.io/tx/4WWfP2gKyuDzE2VNC3eqQvhGsBcyB5TLkguvwcKHLYQkBc3ehxp2iVAwhY8QX47P8wAtJozJSqZnq3YAAWTmhhVJ?cluster=devnet)). Also there: the sample menu (pay code and five prices), a typed $2.50 ("Covers it" on test SOL) and the sample menu's $6.50 ("Short by"), a watch saved and shown on Home, a US$45 bill split three ways into Solana Pay codes. Recordings: [`research/video-2026-12-15`](research/video-2026-12-15).
- **2.0.0 (Dec 13 2026)** changed every screen. Its screens were walked on an Android emulator: first launch, Home, the camera, a typed price, watching a price, a photo of the test card (the pay code and all five prices were read), the pay screen from a `solana:` link, a split's codes, Get paid, Activity and Settings. The receipt screen was opened on the real Dec 12 payment and showed Solana's own answer: finalized, fee 0.000047 SOL. The payments above were made with versions 1.3 and 1.4; the code that builds, signs and confirms a payment is unchanged since.
- **2.0.1 (Dec 13 2026)** fixes a miss found on a real phone the same day: a photo of a dense pay code on a monitor came back as "no code", because the screen's own dots drowned the code at full size. A photo with no code at full size is now read again at six smaller sizes by a second reader (ZXing), then once more by the first. The exact photo that failed is a unit test, and on an emulator it now opens the pay screen. Also: the Pay button is off, and says why, when the wallet cannot cover the payment; a new app icon.
- **93 unit tests pass** (73 app, 20 server; Dec 15 2026; [run on every push by GitHub Actions](https://github.com/AbrahamPaulJ/price-lens/actions/workflows/ci.yml), where `scripts/check-readme.mjs` also holds this page's numbers to the code and to the test reports): a real photo of a code on a monitor, reading one camera frame for prices and codes, where an outline lands on the screen, the watch list's sums and when an alert is due, price reading in nine formats, Solana Pay codes, the split's exact shares and its payment check (against the two real payments above), the SOL and USDC transfers byte for byte against @solana/web3.js and @solana/spl-token, the coin check against a stand-in server (real USD Coin, look-alike, unknown coin, CoinGecko down), which of your coins covers a price and in what order, the test payment's code check and when test SOL is sent, the order values are set in at start-up, and the server's test-shop code, paid check, trend and pool routes.

## How CoinGecko API is used

The app never talks to CoinGecko directly: a small server holds the key, so no key ships in the APK.

| Endpoint | Used for |
|---|---|
| `/simple/price` with 44 `vs_currencies` and 24-hour change | What one coin costs in your money; the exact SOL a payment sends and the US$50 check; today's move behind the spend-or-hold line |
| `/onchain/networks/solana/tokens/{address}` and its `/info`, then `/coins/{id}` | Which coin a payment code asks for (its name, price and freeze authority), and whether it is the USD Coin CoinGecko lists or a copy |
| `/onchain/wallets/{address}/balances` | The coins in a connected wallet, so a price shows in what you actually hold |
| `/coins/markets` with `sparkline` and `price_change_percentage=7d,30d` | Each coin's 7-day and 30-day move and its 7-day line; names, symbols and logos |
| `/coins/solana/market_chart` (30 days, your money) | "Nov 15: X SOL · today: Y SOL", and how much dearer or cheaper that is in SOL |
| `/onchain/networks/solana/tokens/multi/{addresses}` with `top_pools` | A coin's market cap (under US$50M counts as small in "which coin covers it") and how much money its top pool holds |
| `/search` | Adding any coin |

## How Solana is used

- **Seeker Connect** (Mobile Wallet Adapter) to connect, and to sign and send payments.
- **Seeker names and Genesis Tokens,** read from mainnet as `@solana-mobile/skr-domain` and `skr-genesis-token` do (`Seeker.kt`).
- **Solana Pay:** reads `solana:` codes and links (SOL and `spl-token` USDC), and makes them.
- **Transfers built on the phone,** with a shop's references and memo (`Pay.kt`, `research/reference-check.mjs`); **payments confirmed** by polling the signature until Solana confirms it.

## Honest limits

- Few shops show a Solana Pay code yet, so paying a shop is the rarest use; splitting a bill, being paid back and checking a price need no shop. Split was tested on devnet with a test wallet as the friend.
- The SOL amount is CoinGecko's price, not an exchange quote; a code that names its own amount is paid that amount. The day, week and month lines say what moved, not what will.
- Tested on a Galaxy S25 Ultra, not on a Seeker. Solflare and Fake Wallet sign and send; Phantom (email login, 26.45.0) never showed its approval sheet. Wallets see the app as its GitHub page (Solflare flagged the workers.dev address as a scam site), so Fake Wallet marks it unverified; our own domain would fix that.
- Real payments are capped at US$50. USDC was paid on devnet only.
- Alerts for watched prices are checked about every 15 minutes at the soonest (Android's limit for background work) and can come later when the phone saves battery. A watched price compares CoinGecko's SOL price on two days; it does not know what the shop charges today.

## Build it

- App: `price-lens/`, Kotlin and Jetpack Compose, from Solana Mobile's `kotlin-compose-minimal` template. `./gradlew assembleDebug`, tests with `./gradlew testDebugUnitTest`.
- Server: `server/`, a Cloudflare Worker. `npm test` needs no key and no network; `npm run dev` with a CoinGecko Pro API key as `COINGECKO_API_KEY` in `.env` (see `.env.example`).
- `node scripts/check-readme.mjs` checks this page against the code: the test counts, the 44 currencies, the tap's 0.05 SOL, every file it links.

**dApp Store:** the listing, checked field by field against Solana Mobile's rules, with icon, banner and [terms of use](https://price-lens.longtail-apps.workers.dev/terms), and [five framed screenshots](store/shots), is ready in [`store/`](store/listing.md); not submitted. Licence: MIT ([LICENSE](LICENSE)). Fonts and libraries: [NOTICE.md](NOTICE.md). Built with help from Claude Code. [Powered by Coingecko API](https://www.coingecko.com/en/api). Prices are CoinGecko's; conversions and labels are worked out by Price Lens. Not financial advice.

## Also by me in Long Tail

Separate projects, one per track, each built on its own:

- **Cardboard Crowd** (Analytics): who really bought a new Solana coin, drawn as a stadium. https://github.com/AbrahamPaulJ/cardboard-crowd
- **Touch Odds** (Trading): the odds price reaches your liquidation or stop within 1 hour and 24 hours. https://github.com/AbrahamPaulJ/touch-odds
- **Hand-Made** (AI Agents): an agent that says BLOCK on hand-made Solana pools and writes it to Solana. https://github.com/AbrahamPaulJ/hand-made
- **Clink or Clunk** (Consumer): paste a message about crypto and see which parts are lies. https://github.com/AbrahamPaulJ/clink-or-clunk
