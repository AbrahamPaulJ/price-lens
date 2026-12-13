"""Draws the Price Lens app icon: a glowing lens (mint to violet ring, glassy highlight) with our own mark inside it,
a cream price tag, on a near-black tile with soft violet and mint sweeps. Everything is drawn on the 108 by 108
adaptive-icon grid; the lens and tag stay inside the 66-wide safe circle.

usage: python store/make_icon.py sheet <out.png>     the review sheet only (masks, sizes, wallpapers)
       python store/make_icon.py banner [out.png]    the store banner (store/banner-1200x600.png)
       python store/make_icon.py write               the app's icon files, store/icon-512.png, the site's favicon and the sheet
"""
import math
import pathlib
import sys

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
RES = HERE.parent / "price-lens" / "app" / "src" / "main" / "res"
K = 16                      # work dots per grid unit
W = 108 * K
INK, PAPER, MINT, SKY, VIOLET, INDIGO = (11, 12, 17), (246, 241, 231), (124, 245, 196), (56, 189, 248), (168, 85, 247), (99, 102, 241)
CX, CY, R, RING = 49.0, 49.0, 18.5, 6.4          # the lens: centre, radius to the middle of the ring, ring width
HANDLE = ((63.6, 63.6), (73.2, 73.2), 8.2)       # from, to, width
TAG = [(-10.2, 0), (-4.6, -6.0), (9.0, -6.0), (9.0, 6.0), (-4.6, 6.0)]   # the tag before it is turned, around the lens centre
TAG_TURN, TAG_HOLE = -30.0, ((-4.9, 0.0), 1.55)


def blur(im, units): return im.filter(ImageFilter.GaussianBlur(units * K))
def u(*v): return [x * K for x in v]
def mix(a, b, t): return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def ramp(stops, t):
    """Colour at t (array, 0 to 1) along a list of (place, colour) stops."""
    out = np.zeros(t.shape + (3,), np.float32)
    for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
        m = (t >= p0) & (t <= p1); f = ((t - p0) / max(p1 - p0, 1e-6))[m]; f = f * f * (3 - 2 * f)
        for i in range(3): out[..., i][m] = c0[i] + (c1[i] - c0[i]) * f
    return out


def turned(points, deg, cx=CX, cy=CY):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return [(cx + x * c - y * s, cy + x * s + y * c) for x, y in points]


def tag_mask(grow=0.0):
    """The tag's shape with rounded corners and its string hole punched out."""
    m = Image.new("L", (W, W), 0); d = ImageDraw.Draw(m)
    pts = [tuple(u(*p)) for p in turned(TAG, TAG_TURN)]
    d.polygon(pts, fill=255); d.line(pts + pts[:2], fill=255, width=int((1.6 + grow) * K), joint="curve")
    hx, hy = turned([TAG_HOLE[0]], TAG_TURN)[0]; r = TAG_HOLE[1]
    d.ellipse(u(hx - r, hy - r, hx + r, hy + r), fill=0)
    return m


def lens_masks():
    ring = Image.new("L", (W, W), 0); d = ImageDraw.Draw(ring)
    o, i = R + RING / 2, R - RING / 2
    d.ellipse(u(CX - o, CY - o, CX + o, CY + o), fill=255); d.ellipse(u(CX - i, CY - i, CX + i, CY + i), fill=0)
    handle = Image.new("L", (W, W), 0); d = ImageDraw.Draw(handle)
    (ax, ay), (bx, by), w = HANDLE
    d.line(u(ax, ay, bx, by), fill=255, width=int(w * K)); r = w / 2
    d.ellipse(u(bx - r, by - r, bx + r, by + r), fill=255)
    glass = Image.new("L", (W, W), 0); ImageDraw.Draw(glass).ellipse(u(CX - i, CY - i, CX + i, CY + i), fill=255)
    return ring, handle, glass


def foreground():
    ring, handle, glass = lens_masks()
    yy, xx = np.mgrid[0:W, 0:W].astype(np.float32) / K
    # Ring colour goes round the circle (0 = top, clockwise); it is mint where the handle joins, as in a real light sweep.
    ang = (np.degrees(np.arctan2(xx - CX, -(yy - CY))) % 360) / 360
    ring_rgb = ramp([(0, MINT), (.17, SKY), (.29, VIOLET), (.385, MINT), (.5, SKY), (.64, VIOLET), (.80, SKY), (.92, MINT), (1, MINT)], ang)
    along = np.clip(((xx - HANDLE[0][0]) + (yy - HANDLE[0][1])) / (2 * (HANDLE[1][0] - HANDLE[0][0] + 4)), 0, 1)
    handle_rgb = ramp([(0, MINT), (.45, SKY), (1, VIOLET)], along)
    hm = np.asarray(handle, np.float32)[..., None] / 255; rm = np.asarray(ring, np.float32)[..., None] / 255
    rgb = ring_rgb * rm + handle_rgb * hm * (1 - rm)
    body = ImageChops.lighter(ring, handle)
    colour = Image.fromarray(np.clip(rgb / np.maximum(np.maximum(rm, hm), 1e-3), 0, 255).astype(np.uint8), "RGB")
    solid = Image.merge("RGBA", (*colour.split(), body))
    # The glow: the same colours, spread out, twice (a tight halo and a wide one).
    spread = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8), "RGB")
    out = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    for units, strength in ((5.0, 1.5), (1.8, 1.25)):
        a = blur(body, units).point(lambda v, s=strength: min(255, int(v * s * .62)))
        g = blur(spread, units); n = np.asarray(blur(body, units), np.float32)[..., None] / 255
        gc = Image.fromarray(np.clip(np.asarray(g, np.float32) / np.maximum(n, .02), 0, 255).astype(np.uint8), "RGB")
        out = Image.alpha_composite(out, Image.merge("RGBA", (*gc.split(), a)))
    # The glass: dark, a touch of teal at the rim, a soft highlight top left.
    d = np.sqrt((xx - CX) ** 2 + (yy - CY) ** 2) / (R - RING / 2)
    g_rgb = ramp([(0, (6, 8, 13)), (.7, (7, 11, 17)), (1, (12, 34, 40))], np.clip(d, 0, 1))
    out = Image.alpha_composite(out, Image.merge("RGBA", (*Image.fromarray(g_rgb.astype(np.uint8), "RGB").split(), glass.point(lambda v: int(v * .96)))))
    hi = Image.new("L", (W, W), 0); dr = ImageDraw.Draw(hi); r = R - RING / 2 - 1.2
    dr.ellipse(u(CX - r, CY - r, CX + r, CY + r), fill=255); dr.ellipse(u(CX - r + 2.6, CY - r + 3.4, CX + r + 4.5, CY + r + 5.5), fill=0)
    fade = np.clip(1.15 - (xx - (CX - r)) / (r * 1.5), 0, 1) * np.clip(1.2 - (yy - (CY - r)) / (r * 1.25), 0, 1)
    hi = Image.fromarray((np.asarray(blur(hi, .5), np.float32) * fade * .72).astype(np.uint8), "L")
    out = Image.alpha_composite(out, Image.merge("RGBA", (*Image.new("RGB", (W, W), (225, 255, 248)).split(), hi)))
    # The tag: cream, lit from the top left, with a faint mint glow so it sits in the same light as the ring.
    tag = tag_mask(); ta = blur(tag, 2.2).point(lambda v: int(v * .42))
    out = Image.alpha_composite(out, Image.merge("RGBA", (*Image.new("RGB", (W, W), MINT).split(), ImageChops.multiply(ta, glass))))
    lit = np.clip(((xx - CX) + (yy - CY)) / 26 + .5, 0, 1)
    t_rgb = ramp([(0, (255, 252, 244)), (.55, PAPER), (1, (214, 226, 214))], lit)
    out = Image.alpha_composite(out, Image.merge("RGBA", (*Image.fromarray(t_rgb.astype(np.uint8), "RGB").split(), tag)))
    # A dollar sign cut into the tag, in the app's own headline font.
    font = ImageFont.truetype(str(RES / "font" / "space_grotesk.ttf"), int(9.6 * K))
    try: font.set_variation_by_axes([700])
    except Exception: pass
    sign = Image.new("L", (W, W), 0); sx, sy = turned([(2.6, 0.1)], TAG_TURN)[0]
    ImageDraw.Draw(sign).text(u(sx, sy), "$", font=font, fill=255, anchor="mm")
    sign = sign.rotate(-TAG_TURN, center=tuple(u(sx, sy)), resample=Image.BICUBIC)
    out = Image.alpha_composite(out, Image.merge("RGBA", (*Image.new("RGB", (W, W), (14, 20, 24)).split(), ImageChops.multiply(sign, tag))))
    # The ring and handle on top, with a thin light edge along the top left of the ring.
    out = Image.alpha_composite(out, solid)
    edge = Image.new("L", (W, W), 0); o = R + RING / 2 - .55
    ImageDraw.Draw(edge).arc(u(CX - o, CY - o, CX + o, CY + o), 170, 300, fill=255, width=int(.75 * K))
    out = Image.alpha_composite(out, Image.merge("RGBA", (*Image.new("RGB", (W, W), (255, 255, 255)).split(), blur(edge, .35).point(lambda v: int(v * .5)))))
    return out


def background():
    yy, xx = np.mgrid[0:W, 0:W].astype(np.float32) / K
    base = np.zeros((W, W, 3), np.float32) + np.array((13, 14, 22), np.float32)

    def glow(cx, cy, rx, ry, colour, strength):
        d = ((xx - cx) / rx) ** 2 + ((yy - cy) / ry) ** 2
        return np.exp(-d * 1.6)[..., None] * np.array(colour, np.float32) * strength

    def sweep(cx, cy, r, colour, strength, reach):
        """A glassy sweep of light: a big circle's inside, brightest along its curved edge, fading further in."""
        s = r - np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
        edge = np.clip(s / .5 + .5, 0, 1)
        return (edge * (.20 + .80 * np.exp(-np.clip(s, 0, None) / reach)))[..., None] * np.array(colour, np.float32) * strength

    base += glow(6, 10, 60, 60, VIOLET, .16) + glow(104, 100, 60, 60, (45, 212, 170), .13)
    base += sweep(14, 8, 45, VIOLET, .46, 15) + sweep(100, 104, 40, (38, 200, 165), .42, 14) + sweep(118, -6, 34, INDIGO, .22, 12)
    # Darker behind the lens, so the glow reads.
    d = np.sqrt((xx - 51) ** 2 + (yy - 51) ** 2) / 34
    shade = (1 - np.exp(-d * d * 1.3) * .5)[..., None]
    return Image.fromarray(np.clip(base * shade, 0, 255).astype(np.uint8), "RGB")


def mono_xml():
    """The one-colour layer for themed icons: the ring, the handle and the tag (with its hole), as a vector."""
    o = R
    pts = turned(TAG, TAG_TURN); (hx, hy) = turned([TAG_HOLE[0]], TAG_TURN)[0]; r = TAG_HOLE[1]
    tag = "M" + "L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + "z" + f"M{hx - r:.2f},{hy:.2f}a{r},{r} 0,1 0,{2 * r:.2f} 0a{r},{r} 0,1 0,{-2 * r:.2f} 0z"
    (ax, ay), (bx, by), w = HANDLE
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- The icon in one colour, for themed icons: a lens with a price tag inside. Drawn by store/make_icon.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:strokeColor="#FFFFFF" android:strokeWidth="{RING}" android:fillColor="#00000000"
        android:pathData="M{CX},{CY}m-{o},0a{o},{o} 0,1 1,{2 * o} 0a{o},{o} 0,1 1,-{2 * o} 0" />
    <path android:strokeColor="#FFFFFF" android:strokeWidth="{w}" android:strokeLineCap="round"
        android:pathData="M{ax},{ay}L{bx},{by}" />
    <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:strokeColor="#FFFFFF" android:strokeWidth="1.6" android:strokeLineJoin="round"
        android:pathData="{tag}" />
</vector>
'''


def mono_image(colour, ground):
    ring, handle, _ = lens_masks(); m = ImageChops.lighter(ImageChops.lighter(ring, handle), tag_mask())
    return Image.composite(Image.new("RGB", (W, W), colour), Image.new("RGB", (W, W), ground), m)


def masked(full, shape, size):
    """What a launcher shows: the middle 72 of the 108 grid, cut to the launcher's shape."""
    a, b = 18 * K, 90 * K; im = full.crop((a, a, b, b)); n = im.width
    m = Image.new("L", (n, n), 0); d = ImageDraw.Draw(m)
    if shape == "circle": d.ellipse([0, 0, n - 1, n - 1], fill=255)
    elif shape == "rounded": d.rounded_rectangle([0, 0, n - 1, n - 1], radius=n * .18, fill=255)
    else:  # squircle: a superellipse
        yy, xx = np.mgrid[0:n, 0:n].astype(np.float32); c = (n - 1) / 2
        m = Image.fromarray(((np.abs((xx - c) / c) ** 4.2 + np.abs((yy - c) / c) ** 4.2) <= 1).astype(np.uint8) * 255, "L")
    out = Image.new("RGBA", (n, n), (0, 0, 0, 0)); out.paste(im, (0, 0), m)
    return out.resize((size, size), Image.LANCZOS)


def sheet(full, path):
    font = ImageFont.truetype(str(RES / "font" / "inter.ttf"), 22); small = ImageFont.truetype(str(RES / "font" / "inter.ttf"), 17)
    shapes = ("circle", "squircle", "rounded"); col = 400; top = 70
    im = Image.new("RGB", (col * 3 * 2, top + 400 + 250 + 250), (0, 0, 0)); d = ImageDraw.Draw(im)
    themed = (mono_image((208, 228, 255), (30, 42, 62)), mono_image((20, 44, 80), (214, 228, 255)))
    for side, (wall, ink) in enumerate((((236, 232, 224), (30, 30, 30)), ((22, 26, 38), (230, 230, 230)))):
        x0 = side * col * 3; d.rectangle([x0, 0, x0 + col * 3, im.height], fill=wall)
        d.text((x0 + 24, 22), ("Light" if side == 0 else "Dark") + " wallpaper", font=font, fill=ink)
        for i, s in enumerate(shapes):
            cx = x0 + i * col + col // 2
            big = masked(full, s, 300); im.paste(big, (cx - 150, top + 30), big)
            d.text((cx, top + 352), {"circle": "Circle", "squircle": "Squircle", "rounded": "Rounded square"}[s], font=small, fill=ink, anchor="mm")
            for size, label, dx in ((144, "48 dp (xxhdpi)", -80), (96, "48 dp (xhdpi)", 70)):
                sm = masked(full, s, size); im.paste(sm, (cx + dx - size // 2, top + 400 + 90 - size // 2), sm)
            d.text((cx, top + 400 + 190), "Launcher size", font=small, fill=ink, anchor="mm")
            t = masked(themed[side].convert("RGBA"), s, 144); im.paste(t, (cx - 72, top + 650 + 80 - 72), t)
            d.text((cx, top + 650 + 180), "Themed (one colour)", font=small, fill=ink, anchor="mm")
    im.save(path)


def banner(bg, fg, path):
    """The store banner, 1200 by 600: the icon's own ground and lens on the left, the name and what it does on the right."""
    im = bg.resize((1200, 600), Image.LANCZOS).convert("RGBA")
    shade = Image.new("L", (1200, 600), 0); ImageDraw.Draw(shade).rectangle([430, 0, 1200, 600], fill=120)
    im = Image.alpha_composite(im, Image.merge("RGBA", (*Image.new("RGB", (1200, 600), INK).split(), shade.filter(ImageFilter.GaussianBlur(120)))))
    unit = 6.6; lens = fg.resize((int(108 * unit), int(108 * unit)), Image.LANCZOS)
    im.alpha_composite(lens, (int(255 - 52.5 * unit), int(300 - 52.5 * unit)))
    d = ImageDraw.Draw(im)
    head = ImageFont.truetype(str(RES / "font" / "space_grotesk.ttf"), 104)
    try: head.set_variation_by_axes([700])
    except Exception: pass
    text = lambda size: ImageFont.truetype(str(RES / "font" / "inter.ttf"), size)
    d.text((520, 232), "Price Lens", font=head, fill=PAPER, anchor="lm")
    d.text((524, 332), "Point at a price. See it in crypto. Pay.", font=text(35), fill=MINT, anchor="lm")
    d.text((524, 392), "Prices: Powered by Coingecko API", font=text(25), fill=(154, 160, 166), anchor="lm")
    im.convert("RGB").save(path)


def main():
    bg = background(); fg = foreground()
    full = Image.alpha_composite(bg.convert("RGBA"), fg)
    if sys.argv[1] == "banner": banner(bg, fg, sys.argv[2] if len(sys.argv) > 2 else HERE / "banner-1200x600.png"); return
    if sys.argv[1] == "sheet": sheet(full, sys.argv[2]); full.resize((1024, 1024), Image.LANCZOS).save(pathlib.Path(sys.argv[2]).with_name("icon-full.png")); return
    for name, px in (("mdpi", 108), ("hdpi", 162), ("xhdpi", 216), ("xxhdpi", 324), ("xxxhdpi", 432)):
        d = RES / f"mipmap-{name}"
        bg.resize((px, px), Image.LANCZOS).save(d / "ic_launcher_bg.webp", quality=90, method=6)
        fg.resize((px, px), Image.LANCZOS).save(d / "ic_launcher_fg.webp", lossless=True, method=6)
        legacy = px * 48 // 108
        masked(full, "rounded", legacy).save(d / "ic_launcher.webp", lossless=True, method=6)
        masked(full, "circle", legacy).save(d / "ic_launcher_round.webp", lossless=True, method=6)
    (RES / "drawable" / "ic_launcher_mono.xml").write_text(mono_xml(), encoding="utf-8")
    # The store icon: the whole tile, square (the store rounds it itself).
    a, b = 12 * K, 96 * K; full.crop((a, a, b, b)).convert("RGB").resize((512, 512), Image.LANCZOS).save(HERE / "icon-512.png")
    sheet(full, HERE / "icon-sheet.png"); banner(bg, fg, HERE / "banner-1200x600.png")
    # The site's favicon, from the same drawing, kept inside the server's code so it needs no file store.
    import base64, io
    buf = io.BytesIO(); masked(full, "rounded", 96).save(buf, "PNG", optimize=True)
    (HERE.parent / "server" / "src" / "favicon.ts").write_text("// The site's favicon (96 px PNG), drawn by store/make_icon.py from the app icon.\nexport const FAVICON = \"" + base64.b64encode(buf.getvalue()).decode() + "\";\n", encoding="utf-8")


main()
