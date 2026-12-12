"""Cuts the Dec 12 2026 takes into scene clips: work/clips/<id>.mp4 for each scene in cuts.json, its parts joined in order
at a constant 30 fps (screenrecord's own clips have a variable frame rate). Nothing inside a part is changed. "stills" in
cuts.json become scenes too (a screenshot with a slow zoom).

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


def box_shown(clip, dark=True):
    """Times (s) when the whole camera box is on screen (and dark, unless dark=False), from frames at 10 fps."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(clip), "-vf", "fps=10,scale=540:1170", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
                         capture_output=True, check=True).stdout
    frames = np.frombuffer(raw, np.uint8).reshape(-1, 1170, 540, 3).astype(int)
    x0, y0, x1, y1 = (v // 2 for v in BOX)
    def mint(px): r, g, b = px[..., 0], px[..., 1], px[..., 2]; return ((g > 170) & (r < 170) & (b > 120)).mean(axis=-1)
    # The top edge sits behind the "Fit the price in the box" label, so the bottom and side edges are the test.
    bottom = mint(frames[:, y1 - 2, x0 + 20:x1 - 20])
    left, right = mint(frames[:, y0 + 50:y1 - 50, x0 + 2]), mint(frames[:, y0 + 50:y1 - 50, x1 - 2])
    inside = frames[:, y0 + 20:y1 - 20, x0 + 20:x1 - 20].mean(axis=(1, 2, 3))
    # Dark mode (Dec 12 clips): all three edges and a black box. Otherwise (Dec 5 clips, where the price chips cover the
    # bottom edge): both sides only.
    on = ((bottom > .9) & (inside < 40) | (not dark)) & (left > .9) & (right > .9)
    spans, start = [], None
    for i, v in enumerate(list(on) + [False]):
        if v and start is None: start = i
        if not v and start is not None:
            if i - start >= 3: spans.append((start / 10, i / 10))
            start = None
    return spans



def card_view():
    """What the camera box shows in the Dec 5 scenes. Their prices were read from a shared photo of our test card (the photo
    picker is cut), so the box shows that card, labelled so, a little larger than the box so it can drift slowly."""
    w, h = BOX[2] - BOX[0] - 8 + 80, BOX[3] - BOX[1] - 8 + 80
    im = Image.new("RGB", (w, h), (30, 32, 36)); d = ImageDraw.Draw(im)
    card = Image.open(HERE.parent / "research" / "testcard.png").convert("RGB").crop((20, 30, 625, 550))
    sw = w - 150; sh = int(card.height * sw / card.width)
    x, y = (w - sw) // 2, (h - sh) // 2 - 40
    im.paste(card.resize((sw, sh), Image.LANCZOS), (x, y))
    d.text((w // 2, y + sh + 70), "read from a photo of our test card", font=font(32), fill=(185, 185, 185), anchor="mm")
    path = OUT / "card-view.png"; im.save(path); return path


def half_sheet(clip, cut=1160):
    """Times when a half-height sheet sits below the camera box's top part (its top edge under y=cut) and dims the box: the
    box's side edges show dimmed mint above the sheet, and the row just below `cut` is the light sheet."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(clip), "-vf", "fps=10", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
                         capture_output=True, check=True).stdout
    f = np.frombuffer(raw, np.uint8).reshape(-1, 2340, 1080, 3)  # uint8, sliced per test (a 64-bit copy would not fit in RAM)
    side = f[:, 760:cut - 60, BOX[0] + 4].astype(int)
    dim = ((side[..., 1] > 110) & (side[..., 1] < 170) & (side[..., 0] < 110)).mean(axis=1) > .9
    sheet = f[:, cut + 20, 300:780].mean(axis=(1, 2)) > 150
    above = np.array([fr[780:cut - 40, 300:780].mean() for fr in f]) < 30
    on = dim & sheet & above
    spans, start = [], None
    for i, v in enumerate(list(on) + [False]):
        if v and start is None: start = i
        if not v and start is not None:
            if i - start >= 3: spans.append((start / 10, i / 10))
            start = None
    return spans


def testcard_scene(sid):
    """Draws the test card into the empty camera box of a Dec 5 clip (kept as <id>.raw.mp4) while the box is on screen. The clip
    is first held 6 s on its last frame, so a voice line longer than the clip still sees the card moving, not a frozen frame."""
    raw = OUT / f"{sid}.raw.mp4"
    if not raw.exists(): (OUT / f"{sid}.mp4").replace(raw)
    held = OUT / f"{sid}.held.mp4"
    subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", str(raw), "-vf", "fps=30,tpad=stop_mode=clone:stop_duration=6,format=yuv420p",
                    "-c:v", "libx264", "-preset", "medium", "-crf", "16", str(held)], check=True)
    spans = box_shown(held, dark=False)
    if not spans: held.replace(OUT / f"{sid}.mp4"); return spans
    bw, bh = BOX[2] - BOX[0] - 8, BOX[3] - BOX[1] - 8
    when = "+".join(f"between(t,{a},{b})" for a, b in spans)
    drift = f"crop={bw}:{bh}:x='40+30*sin(t*0.45)':y='40+24*sin(t*0.35+1)'"
    half = half_sheet(held); cut = 1160 - BOX[1] - 4
    halfwhen = "+".join(f"between(t,{a},{b})" for a, b in half) or "0"
    # While a half sheet is up, only the box's top part shows, dimmed by the sheet's scrim: the card's top part, dimmed to match.
    subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", str(held), "-loop", "1", "-i", str(card_view()), "-filter_complex",
                    f"[1:v]fps=30,{drift},format=yuv420p,split[m][h];[h]crop={bw}:{cut}:0:0,colorchannelmixer=rr=.7:gg=.7:bb=.7[hm];"
                    f"[0:v][m]overlay={BOX[0] + 4}:{BOX[1] + 4}:shortest=1:enable='{when}'[a];"
                    f"[a][hm]overlay={BOX[0] + 4}:{BOX[1] + 4}:shortest=1:enable='{halfwhen}',format=yuv420p[v]",
                    "-map", "[v]", "-c:v", "libx264", "-preset", "medium", "-crf", "16", str(OUT / f"{sid}.mp4")], check=True)
    held.unlink()
    return spans + [("half",) + h for h in half]


def still_scene(sid, spec):
    """A still image as a phone-sized scene (1080x2340): the image fitted on its own page colour, below the 100 px the cut crops off the top (with room for the zoom)
    off the top, with a slow 4% zoom. Used for the website's screenshot (site-page): nothing on it is changed."""
    shot = Image.open(SRC / spec["image"]).convert("RGB")
    canvas = Image.new("RGB", (1080, 2340), shot.getpixel((5, 5)))
    w = 940; h = int(shot.height * w / shot.width)
    canvas.paste(shot.resize((w, h), Image.LANCZOS), ((1080 - w) // 2, 170))
    png = OUT / f"{sid}.png"; canvas.save(png)
    n = int(spec["seconds"] * 30)
    subprocess.run(["ffmpeg", "-y", "-v", "error", "-loop", "1", "-i", str(png), "-vf",
                    f"scale=2160:4680,zoompan=z='1+0.04*on/{n}':x='iw/2-iw/zoom/2':y='ih/2-ih/zoom/2':d=1:s=1080x2340:fps=30,format=yuv420p",
                    "-frames:v", str(n), "-c:v", "libx264", "-preset", "medium", "-crf", "16", str(OUT / f"{sid}.mp4")], check=True)
    png.unlink()
    print(f"{sid}: still {spec['image']}, {spec['seconds']} s")


for sid, spec in cuts.get("stills", {}).items():
    if not sys.argv[1:] or sid in sys.argv[1:]: still_scene(sid, spec)
for sid in [a for a in sys.argv[1:] if a in cuts.get("testcard", [])] or ([] if sys.argv[1:] else cuts.get("testcard", [])):
    print(f"{sid}: test card shown {testcard_scene(sid)}")
want = [a for a in sys.argv[1:] if a in cuts["scenes"]] or ([] if sys.argv[1:] else list(cuts["scenes"]))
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
