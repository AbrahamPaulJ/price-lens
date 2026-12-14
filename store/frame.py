"""Store screenshots: a real screen of the app inside a drawn frame, with a headline above it.

    python store/frame.py                 # every shot in store/shots.json -> store/shots/<name>.png
    python store/frame.py <out-dir>       # the same, into another folder (for a trial run)

The screen is a real screenshot, untouched apart from being scaled and given round corners. The frame, the headline and
the mint ground are drawn here. shots.json lists, per shot: "from" (the screenshot, relative to the repo), "name", "head"
(one or two lines, split with a newline) and "sub" (one line under it).
"""
import json, pathlib, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent
FONTS = ROOT / "price-lens" / "app" / "src" / "main" / "res" / "font"
W, H = 1080, 1920                  # 9:16, portrait
MINT, INK = (124, 245, 196), (12, 13, 16)
SIDE = 78                          # left edge of the words
PHONE_W = 760                      # the drawn phone's width, bezel included
BEZEL, RADIUS = 16, 64


def font(name, size, weight):
    f = ImageFont.truetype(str(FONTS / name), size)
    try: f.set_variation_by_axes([weight])
    except Exception: pass
    return f


def fit(draw, text, name, size, weight, width):
    """The largest size up to `size` at which every line of `text` fits in `width`."""
    while size > 20:
        f = font(name, size, weight)
        if max(draw.textlength(line, font=f) for line in text.split("\n")) <= width: return f
        size -= 2
    return font(name, size, weight)


def rounded(size, radius):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius, fill=255)
    return m


def frame(shot, out):
    screen = Image.open(ROOT / shot["from"]).convert("RGB")
    im = Image.new("RGB", (W, H), MINT)
    d = ImageDraw.Draw(im)
    head = fit(d, shot["head"], "space_grotesk.ttf", 96, 700, W - 2 * SIDE)
    y = 84
    for line in shot["head"].split("\n"):
        d.text((SIDE, y), line, font=head, fill=INK)
        y += int(head.size * 1.04)
    sub = fit(d, shot["sub"], "inter.ttf", 38, 600, W - 2 * SIDE)
    y += 30
    d.text((SIDE, y), shot["sub"], font=sub, fill=(34, 84, 68))
    top = y + sub.size + 56
    # The phone: an ink body, the real screen inside it. 
    # Sized so the whole screen shows, bottom bar included.
    sw = min(PHONE_W - 2 * BEZEL, int((H - top - 44 - 2 * BEZEL) * screen.width / screen.height))
    sh = round(screen.height * sw / screen.width)
    body = (sw + 2 * BEZEL, sh + 2 * BEZEL)
    x = (W - body[0]) // 2
    shadow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(shadow).rounded_rectangle((x, top + 26, x + body[0], top + 26 + body[1]), RADIUS, fill=120)
    im.paste((0, 60, 44), (0, 0), shadow.filter(ImageFilter.GaussianBlur(34)))
    im.paste(INK, (x, top), rounded(body, RADIUS))
    im.paste(screen.resize((sw, sh), Image.LANCZOS), (x + BEZEL, top + BEZEL), rounded((sw, sh), RADIUS - BEZEL))
    out.mkdir(parents=True, exist_ok=True)
    path = out / (shot["name"] + ".png")
    im.save(path, optimize=True)
    cut = top + body[1] - H
    print(f"{path.name}: {W}x{H}, screen {screen.width}x{screen.height} from {shot['from']}" + (f", {cut} px of the phone below the edge" if cut > 0 else ""))


def main():
    out = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else HERE / "shots"
    for shot in json.loads((HERE / "shots.json").read_text(encoding="utf-8")): frame(shot, out)


if __name__ == "__main__":
    main()
