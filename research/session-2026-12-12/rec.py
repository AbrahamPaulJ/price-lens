"""Film the phone screen for one scene of the Dec 12 session: python rec.py <name> [seconds, default 120, max 180]
Only with Abraham at the phone and his go-ahead. Records with adb screenrecord, pulls the clip to clips/<name>.mp4,
checks the byte length matches the phone's copy, then deletes the phone's copy.
Phone: PHONE env var, default 192.168.0.29:5555 (home Wi-Fi; Tailscale 100.99.46.19 refused adb on Dec 11).
Press Ctrl+C to stop early: the clip is still pulled (screenrecord finalises the file on interrupt)."""
import os, subprocess, sys, time, pathlib
ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
DEV = os.environ.get("PHONE", "192.168.0.29:5555")
name = sys.argv[1]; secs = min(int(sys.argv[2]) if len(sys.argv) > 2 else 120, 180)
remote = f"/sdcard/Movies/pl-{name}.mp4"
out = pathlib.Path(__file__).with_name("clips"); out.mkdir(exist_ok=True); local = out / f"{name}.mp4"
def adb(*a): return subprocess.run([ADB, "-s", DEV, *a], capture_output=True, text=True, encoding="utf-8", errors="replace")
subprocess.run([ADB, "connect", DEV], capture_output=True)
if "device" not in adb("get-state").stdout: sys.exit(f"phone {DEV} not on adb")
print(f"recording {name} for up to {secs} s (Ctrl+C to stop)", flush=True)
p = subprocess.Popen([ADB, "-s", DEV, "shell", "screenrecord", "--bit-rate", "12000000", "--time-limit", str(secs), remote])
try: p.wait()
except KeyboardInterrupt:
    adb("shell", "pkill", "-INT", "screenrecord"); time.sleep(2); p.wait()
time.sleep(1)
size = adb("shell", "stat", "-c", "%s", remote).stdout.strip()
r = adb("pull", remote, str(local))
if r.returncode != 0 or not local.exists(): sys.exit(f"pull failed: {r.stderr.strip()}")
if str(local.stat().st_size) != size: sys.exit(f"SIZE MISMATCH: phone {size} bytes, PC {local.stat().st_size}: pull again before deleting")
adb("shell", "rm", remote)
print(f"saved {local} ({size} bytes), phone copy removed")
