"""Builds video/price-lens-demo.mp4 from the scenes: each card or phone clip with its narration, joined in script order,
music ducked under the voice, loudness for the web (-16 LUFS), and word-by-word captions burned in with ffmpeg-skill's
caption tool (as in the Tensile video). A scene without a clip yet shows a placeholder card, so the cut always builds.

usage: python video/assemble.py <checkout of kajisho5/ffmpeg-skill>      (after tts.py, cards.py and record.py)
"""
import json
import pathlib
import re
import subprocess
import sys

HERE = pathlib.Path(__file__).resolve().parent
WORK = HERE / "work"; SEG = WORK / "segments"; SEG.mkdir(parents=True, exist_ok=True)
SKILL = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else None
LEAD, TAIL = 0.35, 0.45  # quiet before and after each line
INK = "0x0E0F12"
script = json.loads((HERE / "script.json").read_text(encoding="utf-8"))
speech = json.loads((WORK / "durations.json").read_text())["seconds"]
ff = lambda *a: subprocess.run(["ffmpeg", "-y", "-v", "error", *a], check=True)
for old in SEG.glob("*.mp4"): old.unlink()  # segments of scenes no longer in the script would otherwise join the cut

plan, at = [], 0.0
for i, b in enumerate(script["beats"]):
    dur = round(LEAD + speech[b["id"]] + TAIL, 3)
    if b["kind"] == "phone":
        dur = max(dur, b.get("seconds", 0))
    clip, card = WORK / "clips" / f"{b['id']}.mp4", WORK / "cards" / f"{b['id']}.png"
    voice = ["-i", str(WORK / "audio" / f"{b['id']}.wav")]
    aud = f"[1:a]adelay={int(LEAD * 1000)}|{int(LEAD * 1000)},apad,atrim=0:{dur},aformat=sample_rates=48000:channel_layouts=stereo[a]"
    out = SEG / f"{i:02d}-{b['id']}.mp4"
    cut = json.loads(clip.with_suffix(".json").read_text())["from"] if clip.with_suffix(".json").exists() else 0
    if b["kind"] == "phone" and clip.exists():
        # Portrait: the phone screen (status and navigation bars cropped) fills the top, a band below it holds the captions;
        # held on its last frame if the line runs longer.
        v = f"[0:v]crop=1080:2100:0:100,scale=-2:1660:flags=lanczos,pad=1080:1920:(ow-iw)/2:10:color={INK},fps=30,tpad=stop_mode=clone:stop_duration={dur},trim=0:{dur},setsar=1,format=yuv420p[v]"
        ff("-ss", str(cut), "-i", str(clip), *voice, "-filter_complex", v + ";" + aud, "-map", "[v]", "-map", "[a]", "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-c:a", "aac", "-b:a", "160k", str(out))
    else:
        img = card if card.exists() else None
        src = ["-loop", "1", "-i", str(img)] if img else ["-f", "lavfi", "-i", f"color=c={INK}:s=1080x1920"]
        v = f"[0:v]scale=1080:1920,fps=30,trim=0:{dur},setsar=1,format=yuv420p[v]"
        if not img: v = f"[0:v]drawtext=text='{b['id']} (to be filmed)':fontcolor=white:fontsize=60:x=(w-tw)/2:y=(h-th)/2,fps=30,trim=0:{dur},setsar=1,format=yuv420p[v]"
        ff(*src, *voice, "-filter_complex", v + ";" + aud, "-map", "[v]", "-map", "[a]", "-t", str(dur), "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-c:a", "aac", "-b:a", "160k", str(out))
    plan.append({"id": b["id"], "start": at, "speech": speech[b["id"]], "dur": dur}); at += dur
(WORK / "plan.json").write_text(json.dumps({"total": at, "beats": plan}, indent=1))
(WORK / "segments.txt").write_text("".join(f"file 'segments/{p.name}'\n" for p in sorted(SEG.glob("*.mp4"))), encoding="utf-8")
ff("-f", "concat", "-safe", "0", "-i", str(WORK / "segments.txt"), "-c", "copy", str(WORK / "joined.mp4"))
subprocess.run([sys.executable, str(HERE / "music.py")], check=True)

# Voice and music: the music ducks whenever the voice speaks; loudness set for the web.
mix = ("[0:a]asplit=2[voice][key];[1:a]volume=0.32[bed];[bed][key]sidechaincompress=threshold=0.015:ratio=10:attack=15:release=450[duck];"
       "[voice][duck]amix=inputs=2:duration=first:normalize=0,loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000[a]")
# Captions go in the band below the phone, never over the picture (Abraham's rule); cards carry no captions.
ff("-i", str(WORK / "joined.mp4"), "-i", str(WORK / "music.wav"), "-filter_complex", mix, "-map", "0:v", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", "-b:a", "160k", str(WORK / "plain.mp4"))


def stamp(s):
    ms = int(round(s * 1000)); return "%02d:%02d:%02d,%03d" % (ms // 3600000, ms % 3600000 // 60000, ms % 60000 // 1000, ms % 1000)


def chunks(text, limit=52):
    out = []
    for part in re.split(r"(?<=[.?!:])\s+", text):
        while len(part) > limit:
            cut = part.rfind(", ", 0, limit); cut = cut + 1 if cut > 20 else part.rfind(" ", 0, limit)
            out.append(part[:cut].strip()); part = part[cut:].strip()
        out.append(part)
    return [p for p in out if p]


srt = []
for b, p in zip(script["beats"], plan):
    if b.get("captions") is False: continue
    pieces = chunks(b["text"]); weight = sum(len(x) for x in pieces); t = p["start"] + LEAD
    for x in pieces:
        n = p["speech"] * len(x) / weight
        srt.append("%d\n%s --> %s\n%s\n" % (len(srt) + 1, stamp(t), stamp(t + n), x)); t += n
(HERE / "price-lens-demo.srt").write_text("\n".join(srt), encoding="utf-8", newline="\n")
final = HERE / "price-lens-demo.mp4"
if SKILL and (SKILL / "scripts" / "caption.py").exists():
    subprocess.run([sys.executable, str(SKILL / "scripts" / "caption.py"), str(WORK / "plain.mp4"), "--srt", str(HERE / "price-lens-demo.srt"),
                    "--font", "Geist", "--fonts-dir", str(HERE / "fonts"), "--bold", "--size", "8", "--max-lines", "2", "--margin", "4",
                    "--karaoke", "--karaoke-style", "word", "--karaoke-timing", "energy", "--highlight-color", "7CF5C4", "--animate", "pop",
                    "--preset", "slow", "--quality", "22", "--overwrite", "-o", str(WORK / "captioned.mp4")], check=True)
    ff("-i", str(WORK / "captioned.mp4"), "-c", "copy", "-movflags", "+faststart", str(final))
else:
    ff("-i", str(WORK / "plain.mp4"), "-c", "copy", "-movflags", "+faststart", str(final)); print("no caption tool given: built without captions")
print("%.1f s, %.1f MB -> %s" % (at, final.stat().st_size / 1e6, final.name))
