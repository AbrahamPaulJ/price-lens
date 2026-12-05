# How the Price Lens video is made

`price-lens-demo.mp4` is built scene by scene, so any part can be changed without redoing the rest.

| Step | Script | What it makes | Redo when |
|---|---|---|---|
| Words | `script.json` | One scene per beat: `kind` card or phone, `text` (the caption), `say` (what the voice reads, where it needs help) | Any line changes |
| Voice | `tts.py` | `work/audio/<id>.wav`, local Kokoro voice. Unchanged lines are kept | After editing words |
| Cards | `cards.py` | `work/cards/<id>.png`, full-frame titles in the app's colours | After editing a card |
| Phone | `record.py [ids]` | `work/clips/<id>.mp4`, the real phone screen. Each scene sets the app up first, off camera | The app changed in that scene |
| Cut | `assemble.py <ffmpeg-skill>` | `price-lens-demo.mp4` and `.srt`: scenes in order, voice, ducked music, -16 LUFS, word-by-word captions | Always last |

```
%LOCALAPPDATA%\tensile-tts\venv\Scripts\python video/tts.py      # the voice (set up for the Tensile video)
python video/cards.py
python video/record.py                  # every phone scene; or e.g.: python video/record.py worth pay
python video/assemble.py <checkout of github.com/kajisho5/ffmpeg-skill at 6e42a79>
```

A phone scene without a clip shows a "(to be filmed)" placeholder, so the cut always builds. The phone must be on adb
with Price Lens, Fake Wallet and the test card photo (`research/testcard.png`) in Pictures/PriceLens; `record.py`
stops if the phone is showing anything but our apps. The voice is synthetic (Kokoro, run locally), the music is made
from sine waves by `music.py` (no licence of its own), and the font is Geist (SIL OFL, `fonts/`).
