"""The site's test shop, for the video: opens the live page in headless Chrome (phone width), writes its fresh Solana Pay
code to site-link.txt, then waits (up to 150 s) for the page to say Paid, taking a screenshot every 2 s into clips/site/.
usage: python site_demo.py      (pay the code from the phone meanwhile)"""
import pathlib, time
from playwright.sync_api import sync_playwright

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / "clips" / "site2"; OUT.mkdir(parents=True, exist_ok=True)
for f in OUT.glob("*.png"): f.unlink()
with sync_playwright() as p:
    b = p.chromium.launch()
    try:
        pg = b.new_page(viewport={"width": 390, "height": 844}, device_scale_factor=3)
        pg.goto("https://price-lens.longtail-apps.workers.dev/", wait_until="networkidle")
        link = pg.locator("text=solana:").first.inner_text().strip()
        (HERE / "site-link.txt").write_text(link, encoding="utf-8"); print("link", link, flush=True)
        # The whole test-shop card, QR to status line, so "Waiting" and then "Paid" are in every frame.
        card = pg.locator("text=Corner Cafe, a test shop").locator("xpath=ancestor::*[.//*[contains(text(),'solana:')]][1]")
        card.scroll_into_view_if_needed()
        t0 = time.time(); n = 0
        while time.time() - t0 < 150:
            card.screenshot(path=str(OUT / f"{n:03d}.png")); n += 1
            if "Paid." in pg.inner_text("body"): print("paid after", round(time.time() - t0), "s", flush=True); break
            time.sleep(2)
        for _ in range(3): time.sleep(1); card.screenshot(path=str(OUT / f"{n:03d}.png")); n += 1
        print(pg.inner_text("body")[-400:])
    finally:
        b.close()
