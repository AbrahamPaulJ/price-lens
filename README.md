# Price Lens

**Point your phone at any price and see what it costs in crypto. Then pay with your wallet.**

A coffee for A$6.50, a menu in Tokyo, a price tag in Paris: Price Lens reads the price with the camera, on the phone itself, and shows it in SOL, USDC, SKR or any coin you hold, at CoinGecko's live price in 44 currencies. Tap once to show a Solana Pay code for that amount, or to pay a shop's code, signed in your wallet through Seeker Connect. It keeps what you paid, in your own money.

It only makes sense on a phone: the camera reads the price, the wallet signs on the same device, and the code is shown to the person in front of you.

| Point at a price | See what it's worth | Pay a shop's code | What you paid |
|---|---|---|---|
| ![The camera reads a cafe menu](docs/shot1-camera.png) | ![$6.50 is 0.0751 SOL or 4.28 USDC](docs/shot2-worth.png) | ![Paying Corner Cafe 0.02 SOL](docs/shot3-confirm.png) | ![The payment in Australian dollars](docs/shot4-paid.png) |

Screenshots from a Samsung Galaxy S25 Ultra on 5 December 2026, release build, pointed at our test card (`research/testcard.html`: a cafe menu and a devnet Solana Pay code).

## Try it in two minutes

1. Install [the APK from the latest release](https://github.com/AbrahamPaulJ/price-lens/releases/latest) (signed, arm64, Android 8 or newer; SHA-256 beside it), and Solana Mobile's test wallet [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) if you don't have a devnet wallet.
2. Open Price Lens and allow the camera. Point it at a price, or tap **Type** and enter one.
3. Tap the price: you see it in SOL, USDC, SKR, BTC, ETH, BONK and JUP, with today's change.
4. Tap **Connect wallet**, then **Pay a code** and scan a Solana Pay QR (or open any `solana:` link). If your test wallet is empty, tap **Get test SOL**: Price Lens's own tap sends 0.05 devnet SOL.
5. Tap **Pay with your wallet** and approve. The payment shows in **Paid**, in your money, with a link to Solana.

Price Lens starts on **devnet**: play money, nothing real is spent. To try it without a shop, open `research/testcard.html` on a computer and point the phone at it.

## Paying with real SOL

Tap **Devnet** in the top bar and choose **Use real SOL** to pay shops on Solana's main network. Real money gets its own safeguards:

- **The price is held for one minute.** The pay screen shows exactly how much SOL will be sent and counts down; after a minute you must look at a new price before paying. What you see is what is sent, to the lamport.
- **Up to US$50 a payment** while Price Lens is new, checked at CoinGecko's price.
- **Your balance is checked first:** if the wallet can't cover the payment and its fee, the wallet is never asked.
- **A red "Real money" banner** on every pay screen, the full address you're paying, the network fee, the shop's note, and whether the payee holds a Seeker Genesis Token.
- **Your wallet shows the payment and asks you to approve it,** then Price Lens waits for Solana to confirm before calling it paid. History keeps real and play money apart.
- **Shops can find your payment:** the Solana Pay `reference` keys ride on the transfer and the `memo` goes before it, as Solana Pay asks.
- Each network keeps its own wallet connection, so play money and real money never mix.

## Paying a code that asks for USDC

A Solana Pay code with `spl-token=<coin address>` asks to be paid in that coin. Price Lens pays it only when the coin is USDC, and checks which USDC before any price is shown:

- **On Solana's main network the check asks CoinGecko** (through our server, which holds the key): the coin at the code's address must be the one CoinGecko ties to USD Coin, at exactly the Solana address CoinGecko lists for USD Coin. A coin that only borrows the name stops the payment: "This coin is called USDC-SOL, but it is not the USD Coin CoinGecko lists".
- **On devnet the check is Price Lens's own list,** because CoinGecko has no devnet data: only Circle's devnet test USDC (`4zMM…DncDU`) is paid, and the pay screen says the list decided, not CoinGecko. A main-network USDC code on devnet, or the reverse, is refused with "switch to devnet / real money".
- **Then Solana itself is asked:** the coin must belong to the classic token program (Token-2022 coins are refused for now) and have the decimals the check expects; the amount must fit those decimals exactly (never rounded); your wallet must hold the USDC and the SOL for the fee; and the person you're paying must already have a USDC account (Price Lens does not open one for them).
- **The transfer is `transfer_checked`,** built on the phone and byte for byte what `@solana/web3.js` and `@solana/spl-token` build, memo and shop references included (`research/token-check.mjs`), so the token program itself refuses it if the decimals are wrong. The US$50 limit, the one-minute hold and the wait for confirmation work as for SOL.

## Tested on a real phone

- Reads $6.50, A$ 5.20, €12,90, ¥1,200 and Rs 60 off the test card through the camera, and nothing else in view. A price shows only once three frames agree and it sits in the aiming box: early versions misread blurry text as "$86.50".
- Scans the test card's Solana Pay code and pays it on devnet through Seeker Connect and Fake Wallet. Example payments: [cXtSRZ75…MQzbq](https://solscan.io/tx/cXtSRZ75Jk3d6QhDEmCjTNpSoEvo33ZfaXHHH98jZm7aQqUBN4DMMfJJYFZwkwGVtg5NaNBTdprJCbgBT7MQzbq?cluster=devnet).
- Pays a code carrying a shop reference and a memo ("Order 42") on devnet, and Solana confirms it. Looking up the reference on Solana finds the payment, with the memo on it: [2zwQi9W6…FUpPY](https://solscan.io/tx/2zwQi9W6s4XrcWKFvStVRzCh51d5egwsjsTLtmefFc19J35gjy6SeRdMaN9zWcwPcLh7PTCb22KgDHtPme9FUpPY?cluster=devnet).
- **A real SOL payment, approved in Solflare** (Dec 12 2026): 0.0035 SOL for a "Flat white" to Corner Cafe, a demo shop wallet the Price Lens team holds, memo "Price Lens demo", confirmed by Solana: [5aJLarA8…r4b9ntk](https://solscan.io/tx/5aJLarA8P5e21CYZqdSoCuLk86vRpTps9bvKkbdZ4yPBLriWyjoi3HUgQqHqCf4d2wpQ6RVGNdB7j9YXLr4b9ntk).
- **A USDC payment on devnet** through Fake Wallet (same day): 1.5 of Circle's devnet test USDC, memo "Order 43", and the shop's USDC balance went up by exactly 1.5: [7T9wyMo7…uaiVi1m](https://solscan.io/tx/7T9wyMo7sNByJB5dSJpNsxXqa5BNUe3KX6DoCaFxa26YusMzay6YLnsXGKtUtjA1mc6na8N6SGjBuYxiuaiVi1m?cluster=devnet). On the same phone the look-alike "USDC-SOL", a Bonk code and a real-USDC code on devnet were all refused before any wallet was asked.
- **Wallets tried:** Solflare and Solana Mobile's Fake Wallet sign and send. Phantom (an email-login account, version 26.45.0) received the request but never showed its approval sheet, so nothing was sent. Solflare first blocked the payment as "Scam site detected" because of the server's workers.dev address, so the app now introduces itself to wallets with its GitHub page instead.
- With real SOL switched on, refuses before the wallet is asked: a wallet with too little SOL ("Your wallet has 0 SOL… Nothing was sent.") and a 1 SOL payment over the US$50 limit. After a minute the held price runs out, and paying needs a new price first. A wallet that drops the connection mid-payment is reported as "Nothing was spent."
- Reads all five prices from a photo of the test card, each with the right money (a sign on the next line is never borrowed).
- Looks up a real .skr name on the phone and shows its owner's Seeker Genesis Token number.
- Unit tests: price reading in ten formats and line by line, Solana Pay codes (exact amounts to the lamport, references, memos, broken codes refused), the transfer (byte for byte the same as @solana/web3.js), and the .skr account address (the same as `@solana-mobile/skr-domain`). For USDC codes: the `spl-token` code, token accounts (the same as `@solana/spl-token`), the USDC transfer byte for byte, and the coin check against a stand-in server (the real USD Coin, a look-alike, an unknown coin, CoinGecko down, wrong decimals).
- Server: [health](https://price-lens.longtail-apps.workers.dev/api/health), [privacy](https://price-lens.longtail-apps.workers.dev/privacy), and the [asset links](https://price-lens.longtail-apps.workers.dev/.well-known/assetlinks.json). Since version 1.3.2 the app names its GitHub page to wallets (see above), so a wallet that checks asset links shows it as unverified.

## What it does

- **Reads prices with the camera,** on the phone (ML Kit text recognition, bundled, works offline). It understands "$6.50", "A$ 6.50", "€12,90", "1.234,56 €", "¥1,200", "Rs 200", "AUD 15" and more, and uses the money of where you are when a price has no sign.
- **Converts at CoinGecko's live price** into the coins you care about: SOL, USDC, SKR (Seeker's own coin), BTC, ETH, BONK, JUP, the coins in your wallet, and any coin you add.
- **Reads a photo too:** share a photo or screenshot of a menu from any app, or tap **Photo**, and every price in it shows at once.
- **For Seeker owners:** your .skr name and Seeker Genesis Token number appear in the wallet bar. **Pay a .skr name** finds who owns a name like `alice.skr` and pays them. Before any payment, Price Lens checks on Solana's main network whether the person you're paying holds a Seeker Genesis Token, and says so: a simple sign that a real Seeker phone stands behind the address. These checks follow the rules of Solana Mobile's own packages, `@solana-mobile/skr-domain` and `@solana-mobile/skr-genesis-token` (`Seeker.kt`, checked against them in the tests).
- **Ask to be paid:** shows a Solana Pay QR for exactly that amount in SOL.
- **Pay a code:** scans a Solana Pay QR, or opens a `solana:` link from any app, shows the amount in your money, builds the transfer and has your wallet sign and send it. A code that asks for USDC is paid in USDC, after the coin check above.
- **What you paid:** every payment, in your money at the time, with its Solana record.

## How CoinGecko API is used

Prices are the product. The app never talks to CoinGecko directly: a small server holds the key, so no key ships in the APK.

| Endpoint | Used for |
|---|---|
| `/simple/price` with 44 `vs_currencies` and 24-hour change | What one coin costs in your money, refreshed every minute |
| `/coins/markets` | Coin names and symbols |
| `/search` | Adding any coin |
| `/onchain/wallets/{address}/balances` | The coins in a connected wallet |
| `/onchain/networks/solana/tokens/{address}` and `/info`, then `/coins/{id}` | A coin a payment code asks for: what CoinGecko calls it, its decimals, and whether it is the USD Coin CoinGecko lists (its Solana address in `platforms`) or a copy |

## How Solana is used

- **Seeker Connect** (Mobile Wallet Adapter) to connect, and to sign and send payments.
- **Seeker names and Genesis Tokens,** read from mainnet: .skr name accounts (AllDomains), the wallet's primary name, and Token-2022 mints in the Seeker Genesis Token group.
- **Solana Pay:** reads `solana:` codes and links, and makes them.
- **Transfers built on the phone:** a SOL transfer in Solana's own format (`Pay.kt`), byte for byte what @solana/web3.js makes (checked in the tests). With a shop's references and memo, every instruction, account and flag matches @solana/web3.js (`research/reference-check.mjs`). A USDC payment is a `transfer_checked` between the two wallets' associated token accounts, byte for byte what @solana/spl-token makes (`research/token-check.mjs`).
- **Payments confirmed:** after the wallet sends, Price Lens checks the signature's status until Solana confirms it.
- **A devnet tap,** so anyone can try paying: the server signs a 0.05 SOL gift and the phone sends it.

## Build it

- App: `price-lens/`, Kotlin and Jetpack Compose, from Solana Mobile's `kotlin-compose-minimal` template. `./gradlew assembleDebug`, tests with `./gradlew testDebugUnitTest`.
- Server: `server/`, a Cloudflare Worker. `npm run dev` with `COINGECKO_API_KEY` in `.env` (see `.env.example`). Debug builds talk to it through `adb reverse tcp:8793 tcp:8793`.

Built with help from Claude Code. [Powered by Coingecko API](https://www.coingecko.com/en/api). Prices are CoinGecko's; conversions and labels are worked out by Price Lens. Not financial advice.
