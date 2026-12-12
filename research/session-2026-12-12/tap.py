"""Tap a button on the phone by its visible text (substring, case-insensitive): python tap.py "Pay with your wallet"
python tap.py --list   prints every visible text with its centre. Only during the filming session."""
import os, re, subprocess, sys
ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
DEV = os.environ.get("PHONE", "192.168.0.29:5555")
def adb(*a): return subprocess.run([ADB, "-s", DEV, *a], capture_output=True, text=True, encoding="utf-8", errors="replace")
adb("shell", "uiautomator", "dump", "/sdcard/Movies/pl-ui.xml")
xml = adb("shell", "cat", "/sdcard/Movies/pl-ui.xml").stdout
adb("shell", "rm", "/sdcard/Movies/pl-ui.xml")
nodes = []
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    t = (re.search(r' text="([^"]*)"', n) or [None, ""])[1]
    d = (re.search(r' content-desc="([^"]*)"', n) or [None, ""])[1]
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if b and (t or d):
        x1, y1, x2, y2 = map(int, b.groups()); nodes.append((t or d, (x1 + x2) // 2, (y1 + y2) // 2))
if sys.argv[1] == "--list":
    for t, x, y in nodes: print(f"{x:5} {y:5}  {t}")
    sys.exit(0)
want = sys.argv[1].lower()
hits = [n for n in nodes if want in n[0].lower()]
if not hits: sys.exit(f"no '{sys.argv[1]}' on screen; visible: " + " | ".join(t for t, *_ in nodes)[:600])
t, x, y = hits[0]
top = adb("shell", "dumpsys", "activity", "activities").stdout
top = next((l for l in top.splitlines() if "topResumedActivity" in l), "")
if not any(p in top for p in ("com.price_lens", "ResolverActivity", "app.phantom", "fakewallet", "solflare")):
    sys.exit(f"not tapping: the phone is in another app ({top.strip()[:120]})")
adb("shell", "input", "tap", str(x), str(y)); print(f"tapped '{t}' at {x},{y}")
