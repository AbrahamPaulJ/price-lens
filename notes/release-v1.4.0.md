**Split the bill, and a month of CoinGecko data behind every price.**

**Install (judges):** download `price-lens-v1.4.0.apk` below (signed, arm64, Android 8 or newer; SHA-256 beside it), install Solana Mobile's test wallet [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) if you have no devnet wallet, open Price Lens (it starts on devnet: play money), point it at a price or tap Type. To try paying without a shop, open https://price-lens.longtail-apps.workers.dev on a computer and pay its Corner Cafe test code: the page turns to Paid.

- **Split the bill.** From any price, choose how many people (2 to 10) and SOL or USDC: each friend gets their own Solana Pay code for an exact share (the shares add up to the total to the lamport), paying your wallet. Price Lens watches Solana for each code and ticks a share off only when a confirmed payment pays it in full, with who paid and a Solscan link. The split survives closing the app. Tested on a Galaxy S25 Ultra on devnet: a friend's wallet paid two shares of a A$45 bill and both were ticked off.
- **A week and a month from CoinGecko** under each coin: its 7-day and 30-day change in your money and a 7-day line (in US dollars, as CoinGecko gives it, so it is grey unless your money is US dollars).
- **"On 13 Nov this cost 0.375 SOL; today 0.511 SOL":** the price you are looking at, in SOL over CoinGecko's last month, so spend-or-hold rests on a month, not a day.
- **Small coins you hold:** how much money their top pool holds, from CoinGecko's onchain data ("selling much of it would move the price").
- The website is now a landing page with a live devnet test shop.

Android 8 or newer, arm64 (Seeker and other recent phones). Installs over v1.3.2 and earlier (same signing key). Server: https://price-lens.longtail-apps.workers.dev
