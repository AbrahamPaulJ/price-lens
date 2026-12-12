"""Cuts the Dec 12 2026 takes into scene clips: work/clips/<id>.mp4 for each scene in cuts.json, its parts joined in order
at a constant 30 fps (screenrecord's own clips have a variable frame rate). Nothing inside a part is changed.

usage: python video/make_clips.py [ids]
"""
import json
import pathlib
import subprocess
import sys

HERE = pathlib.Path(__file__).resolve().parent
cuts = json.loads((HERE / "cuts.json").read_text(encoding="utf-8"))
SRC = (HERE / cuts["source"]).resolve(); OUT = HERE / "work" / "clips"; OUT.mkdir(parents=True, exist_ok=True)
want = sys.argv[1:] or list(cuts["scenes"])
for sid in want:
    parts = cuts["scenes"][sid]
    args, chains = [], []
    for i, (take, a, b) in enumerate(parts):
        args += ["-ss", str(a), "-t", str(round(b - a, 3)), "-i", str(SRC / f"{take}.mp4")]
        d = round(b - a, 3)  # exactly this long: hold the last frame if the screen sat still (screenrecord sends no frames then), cut any overrun
        chains.append(f"[{i}:v]setpts=PTS-STARTPTS,fps=30,tpad=stop_mode=clone:stop_duration={d},trim=0:{d},setpts=PTS-STARTPTS,scale=1080:2340,setsar=1[v{i}]")
    graph = ";".join(chains) + ";" + "".join(f"[v{i}]" for i in range(len(parts))) + f"concat=n={len(parts)}:v=1:a=0[v]"
    out = OUT / f"{sid}.mp4"
    subprocess.run(["ffmpeg", "-y", "-v", "error", *args, "-filter_complex", graph, "-map", "[v]", "-an",
                    "-c:v", "libx264", "-preset", "medium", "-crf", "16", "-pix_fmt", "yuv420p", str(out)], check=True)
    (OUT / f"{sid}.json").unlink(missing_ok=True)  # no extra trim: the parts above are the cut
    secs = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(out)],
                                capture_output=True, text=True).stdout)
    print(f"{sid}: {secs:.1f} s from {len(parts)} part(s)")
