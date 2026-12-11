"""Open one card's payment code in Price Lens on the phone (fallback when the camera won't scan the PC screen):
python send.py A   (A to E, see cards.py). Only during the session, with Abraham's go-ahead.
Phone: PHONE env var, default 192.168.0.29:5555."""
import os, subprocess, sys
from cards import CARDS
ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
DEV = os.environ.get("PHONE", "192.168.0.29:5555")
link = {k: l for k, *_, l in CARDS}[sys.argv[1].upper()]
# The phone's shell splits on '&', so the code goes in single quotes.
r = subprocess.run([ADB, "-s", DEV, "shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", f"'{link}'", "com.price_lens"], capture_output=True, text=True)
print(r.stdout.strip() or r.stderr.strip())
