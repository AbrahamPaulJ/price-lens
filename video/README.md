# How the Price Lens video is made

`price-lens-demo.mp4` is built scene by scene, so any part can be changed without redoing the rest.

| Step | Script | What it makes | Redo when |
|---|---|---|---|
| Words | `script.json` | One scene per beat: `kind` card or phone, `text` (the caption), `say` (what the voice reads, where it needs help), `label` (where the scene was recorded, shown under the picture) | Any line changes |
| Voice | `tts.py` | `work/audio/<id>.wav`, local Kokoro voice. Unchanged lines are kept | After editing words |
| Cards | `cards.py` | `work/cards/<id>.png`, full-frame titles in the app's colours, with the app's icon | After editing a card |
| Clips | `cut.py [ids]` | `work/clips/<id>.mp4`: each scene's parts cut from a recording and joined, as `cuts.json` lists | A part moves |
| Cut | `assemble.py <ffmpeg-skill>` | `price-lens-demo.mp4` and `.srt`: scenes in order, voice, ducked music, -16 LUFS, word-by-word captions | Always last |

```
%LOCALAPPDATA%\tensile-tts\venv\Scripts\python video/tts.py      # the voice (set up for the Tensile video)
python video/cards.py
python video/cut.py
python video/assemble.py <checkout of github.com/kajisho5/ffmpeg-skill at 6e42a79>
```

The frame is 1080 x 2340, the screen's own shape: the recording fills the width at its real size, and a slim band
below it holds the label and the captions, so nothing covers the picture and nothing is scaled. A scene lasts as long
as the longer of its words and its clip. The voice is synthetic (Kokoro, run locally), the music is made from sine
waves by `music.py` (no licence of its own), and the font is Geist (SIL OFL, `fonts/`).

## The Dec 15 2026 cut, version 2.1.1

Order: hook, title, the camera on a menu, paying its code, the sample menu, a price, which coin covers it, try a test
payment, test SOL by itself, pay, watch a price, split a bill, the real payment of Dec 12, proof, outro.

Where each scene was recorded (the label under the picture says the same):

- **Android emulator, the 2.1.1 release build, Solana Mobile's Fake Wallet, devnet, Dec 15 2026.** The recordings are
  in the repo whole: `research/v211-2026-12-15/` (first launch to a paid receipt and two restarts, one take) and
  `research/video-2026-12-15/` (camera, sample menu and price, typed price, watch, split). `cuts.json` joins parts of
  them and leaves out only waiting; nothing inside a part is changed or sped up.
- **The camera scene** is the emulator's virtual camera looking at our own menu poster
  (`research/video-2026-12-15/menu-poster.png`: the test shop page's pay code and its menu) on the wall of its virtual
  room. The emulator reads a camera frame far more slowly than a phone does (tens of seconds a frame), so the take is
  five minutes long and the scene keeps three short parts of it.
- **The real payment** is the Dec 12 2026 recording of a Galaxy S25 Ultra paying real SOL with version 1.3, approved in
  Solflare (`research/session-2026-12-12/clips/real-sol-7.mp4`, kept off GitHub with the other phone recordings).

Every spoken or carded claim, checked against the recording, the code or the chain:

| Claim | Checked against |
|---|---|
| One look reads the prices and the pay code together | `camera`: "Pay code found, Corner Cafe, 0.001 SOL" and "3 prices found" on one screen, three of the poster's four prices outlined; `Lens.kt` reads text and codes from the same frame |
| On the device, no picture is uploaded | ML Kit's bundled text and barcode readers in `Lens.kt`; README "What leaves your phone" |
| Review, Pay, the wallet approves, confirmed in three seconds | `campay`: receipt "Solana confirmed it in 3 s"; devnet tx 4WWfP2gK...WTmhhVJ, finalized |
| The sample menu: our test card through the same reader as your photos, one pay code, five prices | `sample`: "Pay code found" and "5 prices found"; `MainViewModel.sawPhoto` |
| A price in SOL at CoinGecko's live price, and what it cost a month ago | `price`: "$6.50", "Nov 15: ... SOL, today: ... SOL"; `server/src/trend.ts` |
| Each coin you hold says whether it covers the price or how much it is short; CoinGecko's data decides the order | `covers`: "Covers it" on test SOL, "Short by 2.50" on test USDC; `Cover.kt` |
| Try a test payment pays Corner Cafe, a demo shop we hold, in devnet play money | `trial`: the pay screen's first row; `server/src/shop.ts` |
| The wallet was empty, so Price Lens sends it test SOL by itself; each check has its own line | `testsol`: "Sending you test SOL", then "Your wallet covers it ... Price Lens sent you 0.05"; `Trial.kt` |
| Confirmed in two seconds, the receipt links to the payment | `pay`: "Solana confirmed it in 2 s", "See it on Solscan"; devnet tx TDmwGU7M...n4wmGtN7, finalized |
| Watch a price: cheaper or dearer for someone holding SOL | `watch`: the watch sheet's own words, then Home's Watching card; `Watch.kt` |
| Split a bill: a Solana Pay code for an exact share, ticked off when paid | `split`: "$45.00, 3 people", "Share 2 of 3, scan to pay", "0 of 2 paid"; `Split.kt`; the ticking off was seen on Dec 12 with 1.4.0 (the main README's "Split the bill" line, two devnet payments) and is held by `SplitTest` |
| On Dec 12 a Galaxy S25 Ultra paid 0.0035 real SOL, approved in Solflare; it is on Solscan | `real`: the Dec 12 clip; mainnet tx 5aJLarA8...r4b9ntk, finalized |
| Corner Cafe is a demo shop wallet we hold | its key is kept outside the repo (address EetaVutr...Kohx1Cb) |
