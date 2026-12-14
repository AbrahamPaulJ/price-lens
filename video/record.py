"""Films the phone scenes of video/script.json, one clip per scene, into work/clips/<id>.mp4.
Each scene first puts the app in the state it needs (not filmed), then films its own taps, so any scene can be
re-filmed alone: python video/record.py worth pay. With no ids it films every phone scene.
Needs: the phone on adb (Tailscale, see notes/HANDOFF.md), Price Lens and Fake Wallet installed, the test card photo
in Pictures/PriceLens (research/testcard.png). It stops if someone else is using the phone.
"""
import json
import os
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

HERE = pathlib.Path(__file__).resolve().parent
WORK = HERE / "work"; (WORK / "clips").mkdir(parents=True, exist_ok=True)
ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
DEV = os.environ["PHONE"]  # the phone's adb address, for example 192.168.1.20:5555
APP = "com.price_lens/.MainActivity"
SHOP = "solana:9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM?amount=0.02&label=Corner%20Cafe&message=Two%20flat%20whites"
OURS = ("com.price_lens", "com.solana.mobilewalletadapter.fakewallet", "com.google.android.photopicker", "launcher", "com.anthropic.claude")  # the Claude app: where the phone's owner says "go"


def adb(*a, check=False):
    return subprocess.run([ADB, "-s", DEV, *a], capture_output=True, text=True, encoding="utf-8", errors="replace", check=check).stdout


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/Download/ui.xml"); adb("pull", "/sdcard/Download/ui.xml", str(WORK / "ui.xml")); adb("shell", "rm", "/sdcard/Download/ui.xml")
    return list(ET.parse(WORK / "ui.xml").getroot().iter("node"))


def find(label, start=False):
    for n in nodes():
        for v in (n.get("text", ""), n.get("content-desc", "")):
            if v == label or (start and v.startswith(label)):
                x = [int(k) for k in re.findall(r"\d+", n.get("bounds"))]
                return (x[0] + x[2]) // 2, (x[1] + x[3]) // 2
    return None


def tap(label, start=False, wait=1.5):
    at = find(label, start)
    if not at: raise SystemExit(f"not on screen: {label}")
    adb("shell", "input", "tap", str(at[0]), str(at[1])); time.sleep(wait)


def free():
    """Only film when the phone shows our apps or the home screen: never over someone's own use."""
    focus = adb("shell", "dumpsys", "window")
    m = re.search(r"mCurrentFocus=Window\{[^ ]+ [^ ]+ ([^/}]+)", focus)
    return bool(m) and any(o in m.group(1) for o in OURS)


def start_app():
    adb("shell", "am", "start", "-S", "-n", APP); time.sleep(5)


def choose():
    """Picks the test card in Android's photo picker. The picker shows the owner's own photos, so this is never filmed."""
    tap("Photo", wait=3); tap("Photo taken on", start=True, wait=1.5)


def photo():
    choose(); tap("Done", wait=5)


def connected():
    return any(re.search(r"…", n.get("text", "")) for n in nodes())


# Each scene: (get ready, film). Both run on the phone; only `film` is recorded.
# The picker never appears on film: the photo is chosen before filming, and the cut starts after Done (`cut` below).
def ready_read(): start_app(); choose()
def film_read(): global CUT; time.sleep(0.6); tap("Done", wait=0); CUT = time.time() - T0 + 1.2; time.sleep(4)
def ready_worth(): start_app(); photo()
def film_worth(): time.sleep(1); tap("$6.50", wait=3); adb("shell", "input", "swipe", "540", "1900", "540", "1300", "900"); time.sleep(3)
def ready_connect():
    start_app()
    if connected():
        for n in nodes():
            if "…" in n.get("text", ""): x = [int(k) for k in re.findall(r"\d+", n.get("bounds"))]; adb("shell", "input", "tap", str((x[0] + x[2]) // 2), str((x[1] + x[3]) // 2)); time.sleep(2); break
def film_connect(): time.sleep(1); tap("Connect wallet", wait=3); tap("AUTHORIZE", wait=3)
def ready_pay():
    start_app()
    if not connected(): tap("Connect wallet", wait=3); tap("AUTHORIZE", wait=3)
    adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", f"'{SHOP}'", "com.price_lens"); time.sleep(4)
    if find("Get test SOL"): tap("Get test SOL", wait=12)
    adb("shell", "input", "keyevent", "4"); time.sleep(2)
def film_pay():
    time.sleep(1); adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", f"'{SHOP}'", "com.price_lens"); time.sleep(4)
    tap("Pay with your wallet", wait=3); tap("AUTHORIZE", wait=3); tap("SEND TRANSACTION TO CLUSTER", wait=6)
def ready_history(): start_app()
def film_history(): time.sleep(1); tap("Paid ", start=True, wait=4)


script = json.loads((HERE / "script.json").read_text(encoding="utf-8"))
speech = json.loads((WORK / "durations.json").read_text())["seconds"] if (WORK / "durations.json").exists() else {}
want = sys.argv[1:] or [b["id"] for b in script["beats"] if b["kind"] == "phone"]
adb("connect", DEV) if ":" in DEV else None
for beat in script["beats"]:
    if beat["id"] not in want or beat["kind"] != "phone": continue
    if not free(): raise SystemExit("the phone is in use: stopped before filming " + beat["id"])
    globals()["ready_" + beat["id"]]()
    length = max(beat.get("seconds", 8), speech.get(beat["id"], 0) + 1.5)
    adb("shell", "rm", "-f", "/sdcard/Download/pl_clip.mp4")
    rec = subprocess.Popen([ADB, "-s", DEV, "shell", "screenrecord", "--time-limit", str(int(length + 1)), "/sdcard/Download/pl_clip.mp4"])
    time.sleep(1.0); t0 = T0 = time.time(); CUT = 0.0
    globals()["film_" + beat["id"]]()
    time.sleep(max(0, length - (time.time() - t0)))
    rec.wait(timeout=60); time.sleep(1)
    adb("pull", "/sdcard/Download/pl_clip.mp4", str(WORK / "clips" / f"{beat['id']}.mp4")); adb("shell", "rm", "-f", "/sdcard/Download/pl_clip.mp4")
    # Where the usable picture starts (screenrecord starts about a second before T0).
    (WORK / "clips" / f"{beat['id']}.json").write_text(json.dumps({"from": round(CUT + 1.0, 2) if CUT else 0}))
    print("filmed", beat["id"], "%.1f s" % length, "from %.1f s" % (CUT + 1.0 if CUT else 0), flush=True)
adb("shell", "input", "keyevent", "3")
