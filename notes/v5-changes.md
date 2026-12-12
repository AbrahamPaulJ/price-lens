# Price Lens 1.4.0 (v5): what changed, every claim and its source, phone test

Branch `upgrade/v5`, Dec 12 2026. Why: blind judging scored usefulness 3 and CoinGecko data 3 of 5 ("paying needs a shop
that shows a Solana Pay code"; "CoinGecko is used only for prices and identity"). Two features answer those.

## What changed

**Feature 1: deeper CoinGecko data on the "is worth" screen**
- Server, new file `server/src/trend.ts` (api.ts only dispatches to it, one line, plus `address` added to `/api/wallet` items):
  - `/api/trend?currency=aud&ids=solana,bonk`: per coin `change_7d`, `change_30d`, `spark` (40 points), from
    `/coins/markets?vs_currency=<cur>&ids=..&sparkline=true&price_change_percentage=7d,30d` (cached 10 min); plus `sol_30d`
    from `/coins/solana/market_chart?vs_currency=<cur>&days=30&interval=daily` (cached 15 min; null if CoinGecko fails,
    the coins still come back).
  - `/api/depth?addresses=a,b`: per token `market_cap_usd`, `small` (null or under US$50M), and `pool` = the top pool with the
    most money, from `/onchain/networks/solana/tokens/multi/{addresses}?include=top_pools` (cached 10 min). Native SOL skipped.
- App: `Trend.kt` (parsing, the month maths, short dollars), `Net.trend` / `Net.depth`, the "is worth" sheet shows the new lines.
  The app asks for the trend when a price is picked or its money changed (again after 5 minutes), and for pool data after the
  wallet's coins load.

**Feature 2: split the bill**
- `Split.kt` (exact shares, links, payment check, saving), `SplitScreen.kt` (setup dialog, split sheet, sparkline drawing),
  `Net.signatures` / `Net.transaction` (getSignaturesForAddress, getTransaction jsonParsed), view-model `makeSplit`,
  `checkSplit`, `openSplit`, `endSplit`. A "Split the bill" button on the "is worth" sheet; a "Split 1/3" pill in the top bar
  reopens an open split.
- versionCode 7, versionName 1.4.0.

## Every user-visible claim or number, and where it comes from

### "Is worth" screen

| Text on screen | Source |
|---|---|
| "On 13 Nov this cost 0.0542 SOL; today 0.0737 SOL" | "then" = the price / the FIRST point of CoinGecko `/coins/solana/market_chart?vs_currency=<price's money>&days=30&interval=daily`; "today" = the price / CoinGecko `/simple/price` SOL in that money (the same number the SOL row above uses; if absent, the chart's last point). The date is that first point's date (00:00 UTC) in the phone's date format. **Not "30 days ago":** on Dec 12 2026 ~02:00 UTC the first point was 13 Nov 00:00 UTC, about 29 days back (31 points: 30 daily + now), so the screen names the date. |
| The tiny chart beside it | The same 31 points as "cost of this price in SOL" (price / SOL price), oldest left. Grey, no axis. |
| "7 days +11.1% · 30 days -31.0%" under each coin | CoinGecko `/coins/markets` `price_change_percentage_7d_in_currency` and `price_change_percentage_30d_in_currency`, in the money of the price on screen (vs_currency). One decimal. A missing value is left out, never shown as 0. |
| The small line at the right of each coin | CoinGecko `/coins/markets` `sparkline_in_7d.price` (168 hourly prices) thinned to 40 evenly spaced points, first and last kept. **CoinGecko gives the sparkline in US dollars whatever vs_currency is** (checked Dec 12: USDC sparkline 0.9998 while its AUD price was 1.53), so its shape is the US-dollar shape; its colour (green up, red down) follows the line's own first vs last point, not the percentage beside it. |
| "Its top pool (Pnut / SOL on Raydium) holds US$12k: selling much of it would move the price." | Only for a coin the connected wallet holds (CoinGecko `/onchain/wallets/{address}/balances`, main network, worth US$1 or more, as before) whose CoinGecko onchain `market_cap_usd` is null or under US$50M, and only when CoinGecko lists a top pool with `reserve_in_usd` above 0. Pool = of the `top_pools` CoinGecko returns, the one with the most `reserve_in_usd`; name = the pool's `name`, dex = the pool's dex id, capitalised ("raydium" -> "Raydium"). Money rounded: under US$1k whole dollars, US$1k to 10k one decimal + "k", then whole "k", then "M" / "B" with one decimal. No pool data: no line. A devnet test wallet with nothing on the main network shows no pool lines. |

### Split the bill

| Text on screen | Source |
|---|---|
| "Split A$45.00" | The price on screen (camera, photo or typed), in its money. |
| "Each pays about 0.1275 SOL (A$11.25), at CoinGecko's price now" (setup) | Bill in units = price / CoinGecko `/simple/price` of SOL (or USD Coin for USDC) in that money, rounded half-up to the lamport (or 6-decimal USDC unit), as Price Lens's pay screen already does (`Tokens.unitsFor`); "each" = the largest share, shown rounded by `coins()`; the money = the price / people. Prices older than 90 s are fetched again before the split is made. |
| "N codes to scan, each paying your wallet" | people, minus 1 when "I'm one of them" is ticked. |
| Each share's amount ("0.045 SOL", "7.352942 USDC") | Exact: the bill's units cut into `people` whole shares that add up to exactly the bill; the first `total % people` shares get 1 unit more (so the user's own share 1 takes a remainder unit when they are included). Printed to the last unit. |
| Each share in money ("A$11.25") | bill money x share units / bill units. |
| "... 0.1275 SOL at CoinGecko's price at 14:05 · your own share: ..." | When the split was made; the user's own share = bill minus the friends' shares. |
| The QR / link | `solana:<connected wallet>?amount=<share>&spl-token=<mint, USDC only>&reference=<fresh 32 random bytes>&label=Price%20Lens%20split&message=Share%202%20of%204`. USDC mint: `EPjF…Dt1v` on the main network, Circle's devnet `4zMM…ncDU` on devnet. |
| "✓ Paid" / "Paid by 8aP6…GhgM" / "See it on Solscan" | The app asks the split's network (devnet or main, fixed when the split was made) every 4.5 s while the sheet is open: `getSignaturesForAddress(reference, limit 10, confirmed)`, then `getTransaction(jsonParsed, confirmed)`. A share is ticked only if: status confirmed or finalized; `meta.err` is null; the transaction names the reference; and (SOL) the wallet's own lamport balance went up by at least the share, or (USDC) the wallet's associated token account for exactly that mint, owned by the wallet, went up by at least the share. "Paid by" is the transaction's fee payer (its first account), which is normally the friend's wallet but could be a relayer. One transaction can tick only one share. Polling stops when all are paid or the sheet closes. |
| "A payment with this code paid less than the share, so it isn't counted." (and "failed on Solana", "went to another address", "didn't reach your USDC account", "was in another coin") | The reason the check refused a transaction that named that share's reference. Refused signatures are remembered and not fetched again. |
| "Your wallet has no devnet test USDC account yet, so USDC sent to it couldn't arrive..." | Before a USDC split: `getAccountInfo` of the wallet's associated token account for that mint on the current network. Solana Pay wallets do not open one for the person being paid. |
| "Split 1/3" pill | Paid shares / friends' shares of the saved split. The split (shares, references, who paid, refused signatures) is saved in SharedPreferences ("split") and survives leaving the screen and restarts, until "End this split". |

## Tests and build (Dec 12 2026)

- **App: 37 unit tests pass** (24 before + 13 new: SplitTest 9, TrendTest 4), 3.9 s of test time by the JUnit reports
  (first run 6.3 s). Full `testDebugUnitTest assembleRelease`: 10 min 10 s on the first build, 6 min 54 s on the rebuild.
- **Server: 11 tests pass** (5 before + 6 new in `test/trend.test.ts`), about 0.45 s (`npm test`).
  `npm ci` fails: the server has no `package-lock.json` (and no dependencies), so only `npm test` was run.
- Split tests use two REAL transactions recorded from Solana on Dec 12 2026 (`price-lens/app/src/test/resources/rpc/`: the
  0.0035 SOL mainnet payment and the 1.5 devnet USDC payment from the README) for paid / too little / wrong payee / failed /
  wrong mint / wrong reference / unconfirmed, plus a hand-written v0 transaction with a lookup-table payee. They also confirm
  that Price Lens's USDC account address for Corner Cafe matches the account the real payment used.
- Server route fixtures: numbers and shapes from real CoinGecko answers on Dec 12 2026 (key never printed or saved).
- Release APK (signed, versionCode 7, 1.4.0): `price-lens/app/build/outputs/apk/release/app-release.apk`, 29,720,596 bytes,
  SHA-256 103e67255d1cad6889558a84e404423c43b31d5a94ed4b7c01b4f19716a48127. Not installed, not released.

## Not tested (needs the phone or a deployed server)

- None of the new screens has been seen on a phone: layout, the pager, the QR scan by a real wallet, share/copy.
- The polling against live devnet/mainnet RPC (only recorded transactions were checked).
- The new server routes against live CoinGecko (only the probe that shaped the fixtures); the server is NOT deployed, so the
  release APK talks to the live server that has no `/api/trend` or `/api/depth` yet: until it is deployed the new "is worth"
  lines simply don't appear (the calls fail quietly), and pool lines need the `address` field the live `/api/wallet` lacks.
- Privacy page (worker.ts, owned by the other agent's change): it should add that the token addresses of a connected wallet's
  coins are sent to the server for the pool line, cached 10 minutes.

## What to test on the phone (step by step)

Use devnet first (the default). You need two wallets: yours in Price Lens (Fake Wallet or Solflare on devnet) and a "friend"
wallet that can scan a Solana Pay QR (a second phone, or Solflare on another device; Fake Wallet cannot scan).

1. Install the 1.4.0 APK over 1.3.x. Open it, Type `45` (your money). The "is worth" sheet opens.
2. Under "is worth": a grey line "On <date> this cost X SOL; today Y SOL" with a tiny chart. Check Y equals the SOL row below.
   Change the money (tap the currency pill) to USD: the line and the 7/30-day text should refresh (allow a second or two).
3. Each coin row: "7 days ±x% · 30 days ±y%" and a small line at the right. Spot-check SOL's numbers against coingecko.com
   (the 7d/30d columns in the same currency).
4. Pool line: connect a wallet that holds a small coin on the MAIN network worth US$1 or more (e.g. a few dollars of a
   sub-US$50M Solana token). That coin's row should say "Its top pool (...) holds US$...". Compare with the token's page on
   GeckoTerminal (top pool liquidity). A wallet with no small coins shows no such line: that is correct.
5. Split: tap "Split the bill". Without a wallet it says to connect one. Connect, then choose 4 people, "I'm one of them" ticked,
   SOL. The preview says "3 codes to scan". Tap "Make the codes".
6. The split sheet: "Share 2 of 4" with a QR. Swipe left and right, and tap the numbered chips: shares 2, 3, 4. Check the three
   amounts plus "your own share" add up to the total shown at the top.
7. "Share link" opens Android's share sheet with a `solana:` link; "Copy" puts it on the clipboard (paste it in a note to check
   it has `reference=` and `label=Price%20Lens%20split`).
8. From the friend wallet (devnet SOL; Price Lens's "Get test SOL" works on its own wallet), scan share 2 and approve. Within about
   10 s of Solana confirming, share 2 should show "✓ Paid", "Paid by <friend's address>" and "See it on Solscan" (opens devnet
   Solscan). The top pill reads "Split 1/3".
9. Leave the sheet (swipe down), force-close the app, reopen: the "Split 1/3" pill is there; tap it: share 2 still paid, the
   others waiting with the same QR codes.
10. Too little (optional; wallets pay a Solana Pay code's amount exactly, so this is hard to provoke by hand and is covered by
    the unit tests against the recorded transactions): any payment naming share 3's reference that pays less must NOT tick,
    and the page then shows "paid less than the share".
11. USDC: make a 2-person USDC split on devnet. If your wallet has never held devnet USDC, it refuses with the faucet hint.
    After getting test USDC once (faucet.circle.com, Solana Devnet), pay a share in USDC from the friend wallet: it ticks.
12. "End this split": confirms, then the pill disappears.
13. Optional, real money: switch to Real SOL, split a small amount (e.g. A$2 between 2), pay one share from another real wallet,
    check the tick and the Solscan link (no `?cluster=devnet`).
