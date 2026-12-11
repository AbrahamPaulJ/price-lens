"""Payment-code cards for the Dec 12 filming session, one HTML page to show on the PC screen (the phone camera scans them).
Every code pays the demo shop, a wallet we hold (key in CC/.secrets/price-lens-demo-shop.json), so Abraham's real SOL stays his.
The same codes are printed as text, to send to the phone with `adb shell am start -a android.intent.action.VIEW -d '<code>' com.price_lens`
if the camera struggles. References are fresh public keys made for this session (no secret behind them is needed).
Run: python cards.py  ->  cards.html next to this file."""
import base64, io, qrcode
from pathlib import Path

SHOP = "EetaVutrfKEXeY9zoxinmLjTL1uyBLQXm1bEQKohx1Cb"
USDC_DEV = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU"   # Circle's devnet USDC (Price Lens's own devnet list)
USDC_MAIN = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"  # the USD Coin CoinGecko lists for Solana
LOOKALIKE = "USDC2yom19PGXYCNYSbj7K5je9shQLQ7wfDkcdXyqeB"   # "USDC-SOL": named like USDC, no CoinGecko coin
BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
R_REAL, R_DEV, R_LOOK, R_BONK, R_WRONGNET = ("7jeDgEcT5H6vmtjGQgnzaZQUy2D1Qgpgr7TEtNLunUfK", "AAvsYzF8H2A8soNDmBt47jmp9QtgKApxTiAxVGsWumGz",
    "4Zv1UNWr7stGxiSJYqn5vZinVEdBnVob1sFhNGqE3xuq", "8yaKgExq9zhrT6ebjsmRmXz7CyLVnvsbJbwGyBZTndvG", "aTEcxh9DCxcDFtg4NAMjVDDK9UUEYtVFhfLeN6eDZao")

CARDS = [
    ("A", "Real SOL, about US$0.20", "Flat white", "0.0035 SOL (about US$0.20 at US$57/SOL)",
     f"solana:{SHOP}?amount=0.0035&label=Corner%20Cafe&message=Flat%20white&reference={R_REAL}&memo=Price%20Lens%20demo"),
    ("B", "Devnet test USDC", "Muffin", "1.5 USDC (devnet, play money)",
     f"solana:{SHOP}?amount=1.5&spl-token={USDC_DEV}&label=Corner%20Cafe&message=Muffin&reference={R_DEV}&memo=Order%2043"),
    ("C", "Refusal: a USDC look-alike (real money mode)", "Cookie", "1 'USDC-SOL' (must be refused)",
     f"solana:{SHOP}?amount=1&spl-token={LOOKALIKE}&label=Corner%20Cafe&message=Cookie&reference={R_LOOK}"),
    ("D", "Refusal: another coin (BONK)", "Tea", "1000 BONK (must be refused)",
     f"solana:{SHOP}?amount=1000&spl-token={BONK}&label=Corner%20Cafe&message=Tea&reference={R_BONK}"),
    ("E", "Refusal: real USDC while on devnet / the CoinGecko check line on real money", "Juice", "0.10 USDC",
     f"solana:{SHOP}?amount=0.1&spl-token={USDC_MAIN}&label=Corner%20Cafe&message=Juice&reference={R_WRONGNET}"),
]

def qr(link):
    b = io.BytesIO(); qrcode.make(link, box_size=9, border=2).save(b, format="PNG"); return base64.b64encode(b.getvalue()).decode()

def main():
  blocks = "".join(f"""<section id="{k}"><h2>{k}. {title}</h2><div class=row><img src="data:image/png;base64,{qr(link)}" width="380">
<div><p class=item>Corner Cafe: {item}</p><p>{amount}</p><p class=code>{link}</p></div></div></section>""" for k, title, item, amount, link in CARDS)
  html = f"""<!doctype html><meta charset="utf-8"><title>Price Lens session cards, Dec 12</title>
<style>body{{margin:0;background:#fff;color:#111;font:400 22px system-ui;padding:20px 40px}}section{{min-height:96vh;border-bottom:2px dashed #ccc}}
h2{{font:600 30px system-ui}}.row{{display:flex;gap:40px;align-items:center}}.item{{font:600 48px Georgia,serif;margin:0}}.code{{font:14px monospace;word-break:break-all;color:#555;max-width:640px}}</style>
<p>Scroll so only one code is on screen at a time. Codes A, C, D, E use real-money mode (only A ever reaches the wallet); B uses devnet.
All pay the demo shop {SHOP}, a wallet Price Lens's team holds.</p>{blocks}"""
  out = Path(__file__).with_name("cards.html"); out.write_text(html, encoding="utf-8"); print(out)
  for k, *_, link in CARDS: print(k, link)

if __name__ == "__main__": main()
