"""Draws the full-frame title cards of video/script.json (kind: card) into work/cards/<id>.png, 1080x1920 (portrait),
in the app's own colours: ink background, mint and paper text, the lens icon.

usage: python video/cards.py
"""
import json
import pathlib
import textwrap

from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / "work" / "cards"; OUT.mkdir(parents=True, exist_ok=True)
INK, PAPER, MINT, DIM = (14, 15, 18), (246, 241, 231), (124, 245, 196), (154, 160, 166)
font = lambda size: ImageFont.truetype(str(HERE / "fonts" / "Geist.ttf"), size)


def lens(d, cx, cy, r):
    """The app icon: a mint ring with a handle, three paper bars inside."""
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=MINT, width=int(r * .32))
    d.line([cx + r * .72, cy + r * .72, cx + r * 1.32, cy + r * 1.32], fill=MINT, width=int(r * .42))
    for k, dx in ((-1, 1), (0, -1), (1, 1)):
        y = cy + k * r * .42; w = r * .95; s = r * .2 * dx
        d.polygon([(cx - w / 2 + s, y - r * .1), (cx + w / 2 + s, y - r * .1), (cx + w / 2 - s, y + r * .1), (cx - w / 2 - s, y + r * .1)], fill=PAPER)


for beat in json.loads((HERE / "script.json").read_text(encoding="utf-8"))["beats"]:
    if beat["kind"] != "card": continue
    im = Image.new("RGB", (1080, 1920), INK); d = ImageDraw.Draw(im)  # portrait, like the phone
    lens(d, 540, 640, 100)
    t = beat["title"]; f = font(104 if len(t) < 14 else 84)
    d.text((540, 900), t, font=f, fill=PAPER, anchor="mm")
    lines = textwrap.wrap(beat.get("sub", ""), 34)
    for i, line in enumerate(lines):
        d.text((540, 1030 + i * 58), line, font=font(42), fill=MINT if i == 0 and beat["id"] in ("hook", "title") else DIM, anchor="mm")
    im.save(OUT / f"{beat['id']}.png")
    print("card", beat["id"])
