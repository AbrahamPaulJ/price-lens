"""A test card for Price Lens: a small cafe menu with prices in several forms, and a Solana Pay code (devnet), as one HTML page to show on a screen."""
import base64, io, qrcode
from pathlib import Path
LINK = "solana:9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM?amount=0.02&label=Corner%20Cafe&message=Two%20flat%20whites"
img = qrcode.make(LINK, box_size=10, border=2); b = io.BytesIO(); img.save(b, format="PNG")
html = f"""<!doctype html><meta charset="utf-8"><title>Price Lens test card</title>
<style>body{{margin:0;background:#fff;color:#111;font:600 44px/1.3 Georgia,serif;display:flex;gap:60px;padding:40px}}h1{{font-size:56px;margin:0 0 20px}}td{{padding:6px 30px 6px 0}}.p{{text-align:right}}small{{font:400 22px system-ui;color:#555}}</style>
<div><h1>Corner Cafe</h1><table>
<tr><td>Flat white</td><td class=p>$6.50</td></tr>
<tr><td>Croissant</td><td class=p>A$ 5.20</td></tr>
<tr><td>Pizza (Roma)</td><td class=p>€12,90</td></tr>
<tr><td>Ramen (Tokyo)</td><td class=p>¥1,200</td></tr>
<tr><td>Chai (Mumbai)</td><td class=p>Rs 60</td></tr></table>
<small>A test card for Price Lens. Not a real cafe.</small></div>
<div><img src="data:image/png;base64,{base64.b64encode(b.getvalue()).decode()}" width="420"><br><small>Solana Pay, devnet: 0.02 SOL to "Corner Cafe"</small></div>"""
out = Path(__file__).with_name("testcard.html"); out.write_text(html, encoding="utf-8"); print(out)
