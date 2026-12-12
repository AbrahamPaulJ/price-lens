"""Cuts the Dec 12 2026 takes into scene clips: work/clips/<id>.mp4 for each scene in cuts.json, its parts joined in order
at a constant 30 fps (screenrecord's own clips have a variable frame rate). Nothing inside a part is changed.

The phone lay still during these takes, so its camera box shows black. Where a scene names the code it pays ("codes" in
cuts.json), that code's QR card is drawn inside the camera box, labelled "the shop's code, opened as a link" (the codes were
opened as links, not scanned), and only while the whole box is on screen and dark: never over a sheet or a wallet.

usage: python video/make_clips.py [ids]
"""
import json
import pathlib
import subprocess
import sys

import numpy as np
import qrcode
from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
cuts = json.loads((HERE / "cuts.json").read_text(encoding="utf-8"))
SRC = (HERE / cuts["source"]).resolve(); OUT = HERE / "work" / "clips"; OUT.mkdir(parents=True, exist_ok=True)
sys.path.insert(0, str(SRC.parent)); from cards import CARDS  # the session's own codes  # noqa: E402
BOX = (130, 702, 950, 1636)  # the camera box ("Fit the price in the box") in the 1080x2340 phone frame
font = lambda size: ImageFont.truetype(str(HERE / "fonts" / "Geist.ttf"), size)


def code_card(key):
    """A white card for one code: its QR, what it buys, and how it reached the phone."""
    _, _, item, _, link = next(c for c in CARDS if c[0] == key)
    w, h = BOX[2] - BOX[0] - 60, BOX[3] - BOX[1] - 60
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    d.rounded_rectangle([0, 0, w - 1, h - 1], 36, fill=(255, 255, 255, 255))
    q = qrcode.make(link, border=1).convert("RGB").resize((w - 120, w - 120), Image.NEAREST)
    im.paste(q, (60, 50))
    d.text((w // 2, w - 30), f"Corner Cafe: {item}", font=font(44), fill=(17, 17, 17), anchor="mm")
    d.text((w // 2, w + 30), "the shop's code, opened as a link", font=font(30), fill=(110, 110, 110), anchor="mm")
    path = OUT / f"code-{key}.png"; im.save(path); return path


def box_shown(clip):
    """Times (s) when the whole camera box is on screen and dark, from frames at 10 fps."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(clip), "-vf", "fps=10,scale=540:1170", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
                         capture_output=True, check=True).stdout
    frames = np.frombuffer(raw, np.uint8).reshape(-1, 1170, 540, 3).astype(int)
    x0, y0, x1, y1 = (v // 2 for v in BOX)
    def mint(px): r, g, b = px[..., 0], px[..., 1], px[..., 2]; return ((g > 170) & (r < 170) & (b > 120)).mean(axis=-1)
    # The top edge sits behind the "Fit the price in the box" label, so the bottom and side edges are the test.
    bottom = mint(frames[:, y1 - 2, x0 + 20:x1 - 20])
    left, right = mint(frames[:, y0 + 50:y1 - 50, x0 + 2]), mint(frames[:, y0 + 50:y1 - 50, x1 - 2])
    inside = frames[:, y0 + 20:y1 - 20, x0 + 20:x1 - 20].mean(axis=(1, 2, 3))
    on = (bottom > .9) & (left > .9) & (right > .9) & (inside < 40)
    spans, start = [], None
    for i, v in enumerate(list(on) + [False]):
        if v and start is None: start = i
        if not v and start is not None:
            if i - start >= 3: spans.append((start / 10, i / 10))
            start = None
    return spans


want = sys.argv[1:] or list(cuts["scenes"])
for sid in want:
    parts = cuts["scenes"][sid]
    args, chains = [], []
    for i, (take, a, b) in enumerate(parts):
        args += ["-ss", str(a), "-t", str(round(b - a, 3)), "-i", str(SRC / f"{take}.mp4")]
        d = round(b - a, 3)  # exactly this long: hold the last frame if the screen sat still (screenrecord sends no frames then), cut any overrun
        chains.append(f"[{i}:v]setpts=PTS-STARTPTS,fps=30,tpad=stop_mode=clone:stop_duration={d},trim=0:{d},setpts=PTS-STARTPTS,scale=1080:2340,setsar=1[v{i}]")
    graph = ";".join(chains) + ";" + "".join(f"[v{i}]" for i in range(len(parts))) + f"concat=n={len(parts)}:v=1:a=0[v]"
    out = OUT / f"{sid}.mp4"; plain = OUT / f"{sid}.plain.mp4"
    subprocess.run(["ffmpeg", "-y", "-v", "error", *args, "-filter_complex", graph, "-map", "[v]", "-an",
                    "-c:v", "libx264", "-preset", "medium", "-crf", "16", "-pix_fmt", "yuv420p", str(plain)], check=True)
    key, spans = cuts.get("codes", {}).get(sid), []
    if key and (spans := box_shown(plain)):
        when = "+".join(f"between(t,{a},{b})" for a, b in spans)
        subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", str(plain), "-i", str(code_card(key)), "-filter_complex",
                        f"[0:v][1:v]overlay={BOX[0] + 30}:{BOX[1] + 30}:enable='{when}',format=yuv420p[v]", "-map", "[v]",
                        "-c:v", "libx264", "-preset", "medium", "-crf", "16", str(out)], check=True)
        plain.unlink()
    else:
        plain.replace(out)
    (OUT / f"{sid}.json").unlink(missing_ok=True)  # no extra trim: the parts above are the cut
    secs = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(out)],
                                capture_output=True, text=True).stdout)
    print(f"{sid}: {secs:.1f} s from {len(parts)} part(s); code {key or '-'} shown {spans}")
