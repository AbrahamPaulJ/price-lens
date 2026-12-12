"""Draws the dApp Store listing images from the app's own lens mark (the same drawing as the video cards):
icon-512.png (512x512) and banner-1200x600.png. Font: Geist (SIL OFL, ../video/fonts).

usage: python store/make_assets.py
"""
import pathlib

from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
INK, PAPER, MINT, DIM = (14, 15, 18), (246, 241, 231), (124, 245, 196), (154, 160, 166)
font = lambda size: ImageFont.truetype(str(HERE.parent / "video" / "fonts" / "Geist.ttf"), size)


def lens(d, cx, cy, r):
    """The app mark: a mint ring with a handle, three paper bars inside."""
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=MINT, width=int(r * .32))
    d.line([cx + r * .72, cy + r * .72, cx + r * 1.32, cy + r * 1.32], fill=MINT, width=int(r * .42))
    for k, dx in ((-1, 1), (0, -1), (1, 1)):
        y = cy + k * r * .42; w = r * .95; s = r * .2 * dx
        d.polygon([(cx - w / 2 + s, y - r * .1), (cx + w / 2 + s, y - r * .1), (cx + w / 2 - s, y + r * .1), (cx - w / 2 - s, y + r * .1)], fill=PAPER)


im = Image.new("RGB", (512, 512), INK); lens(ImageDraw.Draw(im), 230, 230, 120); im.save(HERE / "icon-512.png")
im = Image.new("RGB", (1200, 600), INK); d = ImageDraw.Draw(im)
lens(d, 250, 270, 110)
d.text((470, 230), "Price Lens", font=font(96), fill=PAPER, anchor="lm")
d.text((474, 330), "Point at a price. See it in crypto. Pay.", font=font(38), fill=MINT, anchor="lm")
d.text((474, 390), "Prices: Powered by Coingecko API", font=font(26), fill=DIM, anchor="lm")
im.save(HERE / "banner-1200x600.png")
print("icon-512.png, banner-1200x600.png")
