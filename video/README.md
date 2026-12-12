# How the Price Lens video is made

`price-lens-demo.mp4` is built scene by scene, so any part can be changed without redoing the rest.

| Step | Script | What it makes | Redo when |
|---|---|---|---|
| Words | `script.json` | One scene per beat: `kind` card or phone, `text` (the caption), `say` (what the voice reads, where it needs help) | Any line changes |
| Voice | `tts.py` | `work/audio/<id>.wav`, local Kokoro voice. Unchanged lines are kept | After editing words |
| Cards | `cards.py` | `work/cards/<id>.png`, full-frame titles in the app's colours | After editing a card |
| Phone | `record.py [ids]` | `work/clips/<id>.mp4` for `read`, `worth`, `connect`: the real phone screen, each scene set up off camera | The app changed in that scene |
| Dec 12 takes | `make_clips.py [ids]` | `work/clips/<id>.mp4` for the `trend`, `split-*`, `real-*`, `usdc-*`, `site-*` and `refuse-*` scenes, cut from the Dec 12 2026 takes as `cuts.json` lists (`site-page` is a still of the website, slow zoom only) | A part moves |
| Cut | `assemble.py <ffmpeg-skill>` | `price-lens-demo.mp4` and `.srt`: scenes in order, voice, ducked music, -16 LUFS, word-by-word captions | Always last |

```
%LOCALAPPDATA%\tensile-tts\venv\Scripts\python video/tts.py      # the voice (set up for the Tensile video)
python video/cards.py
python video/record.py read worth connect   # the Dec 5 to 6 scenes
python video/make_clips.py                  # the Dec 12 scenes (takes in research/session-2026-12-12/clips, git-ignored)
python video/assemble.py <checkout of github.com/kajisho5/ffmpeg-skill at 6e42a79>
```

A phone scene without a clip shows a "(to be filmed)" placeholder, so the cut always builds. The phone must be on adb
with Price Lens, Fake Wallet and the test card photo (`research/testcard.png`) in Pictures/PriceLens; `record.py`
stops if the phone is showing anything but our apps. The voice is synthetic (Kokoro, run locally), the music is made
from sine waves by `music.py` (no licence of its own), and the font is Geist (SIL OFL, `fonts/`).

## The Dec 12 2026 cut, v4

Order: hook, title, read prices, the worth screen's month and week lines (`trend`), split the bill (`split-make`, `split-paid`),
the real SOL payment in Solflare, devnet USDC, the website's test shop (`site-page`, `site-pay`), one refusal, proof, outro.
The morning takes (real SOL in Solflare on mainnet, devnet USDC and the refusals in Fake Wallet) were filmed on Price Lens 1.3.0 with
`research/session-2026-12-12/rec.py`, the codes opened as Solana Pay links (`send.py`), not scanned. The afternoon takes are Price Lens
1.4.0: `split.mp4` (A$45 typed, the new worth lines, a 3-way split; share 2 paid by a devnet test wallet on our PC, `friend.mjs`),
`split-done.mp4` (the same split after share 3 was paid; the take that paid share 3 hit the wrong spot, so it is a separate clip, and the
voice says "paid later"), and `site.mp4` (the website's test code opened on the phone as a link and paid with Fake Wallet).
`site-page` is a headless Chrome screenshot of the live site taken while that code waited (`site_demo.py`); its QR decodes to the very
link the phone paid (`site-link.txt`). The screenshots only covered the top of the page, so the page's own "Paid." line is not in the
video; the voice says only what the phone shows. `cuts.json` keeps only the steps: it drops waiting (the session's own tool delays,
Solflare's backup reminder and rating popup, the Android "Open with" wallet chooser, the black camera box while a sheet was half up)
and two moments the phone showed something private (the notification shade, a volume panel). Dropped for length: the "Made for Seeker" card, the Bonk refusal and
the real-USDC/wrong-network refusals (in `script.json` "dropped"). Captions sit in a band below the picture.

Every spoken or carded claim, checked against the app, its code or the chain:

| Claim | Checked against |
|---|---|
| 45 Australian dollars; on 13 Nov this cost 0.375 SOL, today 0.51; each coin's 7 and 30 days | worth sheet in `trend` (1.4.0); `server/src/trend.ts`: `/coins/markets` 7-day and 30-day change, `/coins/solana/market_chart?days=30&interval=daily` |
| split: 3 people, you included; each share about 0.17 SOL, 15 dollars | split screen in `split-make` ("Each pays about 0.17 SOL ($15.00)"; shares 0.170164492 SOL, $15.00) |
| Price Lens watches Solana and ticks a share off when it is paid in full | split screen text ("checks Solana every few seconds ... ticks a share off only when a confirmed payment pays it in full") |
| a friend's test wallet pays share two on devnet; everyone has paid | split screen "1 of 2 paid", "Paid by 8Hn5...LJmA" = `node friend.mjs address` (8Hn5aLMa...HBoLJmA, devnet only); `split-done` "Everyone has paid." |
| 0.0035 SOL, "about 31 Australian cents", price held a minute | pay screen (`about $0.31`, home money AUD); `HOLD_MS = 60_000` |
| approved in Solflare; Solana confirmed it | clip; tx 5aJLarA8…r4b9ntk finalized, memo "Price Lens demo" |
| history keeps real and test payments | history sheet in `real-paid` |
| devnet USDC checked against Price Lens's own list, because CoinGecko covers the main network | pay screen text; README USDC section |
| 1.5 USDC reached the shop on devnet | tx 7T9wyMo7…uaiVi1m finalized, memo "Order 43"; shop 14 -> 15.5 devnet USDC (`devnet.mjs status`) |
| the website has a test shop with a fresh code every visit | `server/src/shop.ts` (`page(newReference())`); the screenshot's QR decodes to `site-link.txt` |
| 0.001 SOL on devnet; Solana confirmed it | pay sheet and "Paid 0.001 SOL on devnet. Solana confirmed it." in `site-pay`; reference 8mktFjuP...8xVXXX has tx PgnuLxh2...VCzHTL, finalized, memo "Price Lens site" (devnet `getSignaturesForAddress`) |
| USDC-SOL is not the USD Coin CoinGecko lists; nothing sent | pay screen text |
| Corner Cafe is a demo shop wallet the team holds | `CC/.secrets/price-lens-demo-shop.json` (address EetaVutr…Kohx1Cb) |
| 44 currencies, read on the phone itself | README API table; ML Kit text recognition in `Lens.kt` |
