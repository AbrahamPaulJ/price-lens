# How the Price Lens video is made

`price-lens-demo.mp4` is built scene by scene, so any part can be changed without redoing the rest.

| Step | Script | What it makes | Redo when |
|---|---|---|---|
| Words | `script.json` | One scene per beat: `kind` card or phone, `text` (the caption), `say` (what the voice reads, where it needs help) | Any line changes |
| Voice | `tts.py` | `work/audio/<id>.wav`, local Kokoro voice. Unchanged lines are kept | After editing words |
| Cards | `cards.py` | `work/cards/<id>.png`, full-frame titles in the app's colours | After editing a card |
| Phone | `record.py [ids]` | `work/clips/<id>.mp4` for `read`, `worth`, `connect`: the real phone screen, each scene set up off camera | The app changed in that scene |
| Payments | `make_clips.py [ids]` | `work/clips/<id>.mp4` for the `real-*`, `usdc-*` and `refuse-*` scenes, cut from the Dec 12 2026 takes as `cuts.json` lists | A part moves |
| Cut | `assemble.py <ffmpeg-skill>` | `price-lens-demo.mp4` and `.srt`: scenes in order, voice, ducked music, -16 LUFS, word-by-word captions | Always last |

```
%LOCALAPPDATA%\tensile-tts\venv\Scripts\python video/tts.py      # the voice (set up for the Tensile video)
python video/cards.py
python video/record.py read worth connect   # the Dec 5 to 6 scenes
python video/make_clips.py                  # the Dec 12 payment scenes (takes in research/session-2026-12-12/clips, git-ignored)
python video/assemble.py <checkout of github.com/kajisho5/ffmpeg-skill at 6e42a79>
```

A phone scene without a clip shows a "(to be filmed)" placeholder, so the cut always builds. The phone must be on adb
with Price Lens, Fake Wallet and the test card photo (`research/testcard.png`) in Pictures/PriceLens; `record.py`
stops if the phone is showing anything but our apps. The voice is synthetic (Kokoro, run locally), the music is made
from sine waves by `music.py` (no licence of its own), and the font is Geist (SIL OFL, `fonts/`).

## The Dec 12 2026 cut (2:35)

The real SOL payment (Solflare, mainnet), the devnet USDC payment (Fake Wallet) and the refusals were filmed on the phone with
`research/session-2026-12-12/rec.py`, the codes opened as Solana Pay links (`send.py`), not scanned. `cuts.json` keeps only
the steps: it drops waiting (the session's own tool delays, Solflare's backup reminder and rating popup) and two moments
the phone showed something private (the notification shade, a volume panel). Captions sit in a band below the picture.

Every spoken or carded claim, checked against the app, its code or the chain:

| Claim | Checked against |
|---|---|
| 0.0035 SOL, "about 31 Australian cents", price held a minute | pay screen (`about $0.31`, home money AUD); `HOLD_MS = 60_000` |
| approved in Solflare; Solana confirmed it | clip; tx 5aJLarA8…r4b9ntk finalized, memo "Price Lens demo" |
| history keeps real and test payments | history sheet in `real-paid` |
| devnet USDC checked against Price Lens's own list, because CoinGecko covers the main network | pay screen text; README USDC section |
| 1.5 USDC reached the shop on devnet | tx 7T9wyMo7…uaiVi1m finalized, memo "Order 43"; shop 14 -> 15.5 devnet USDC (`devnet.mjs status`) |
| USDC-SOL is not the USD Coin CoinGecko lists; nothing sent | pay screen text |
| Bonk refused before the wallet is asked | pay screen text, no Pay button |
| real USDC matched against CoinGecko's listing | `server/src/api.ts` `/api/token`: `/onchain/networks/solana/tokens/{address}` then `/coins/{id}` |
| real money code refused on devnet | pay screen text |
| Corner Cafe is a demo shop wallet the team holds | `CC/.secrets/price-lens-demo-shop.json` (address EetaVutr…KQohx1Cb) |
| 44 currencies, read on the phone itself | README API table; ML Kit text recognition in `Lens.kt` |
