"""Cuts recordings into scene clips: work/clips/<id>.mp4 for each scene in cuts.json, its parts joined in order at a
constant 30 fps and 1080x2340. Nothing inside a part is changed; only waiting between parts is left out.

cuts.json: {"scenes": {"<id>": [["<recording, relative to the repo>", from_seconds, to_seconds], ...]}}

usage: python video/cut.py [ids]
"""
import json
import pathlib
import subprocess
import sys

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent
OUT = HERE / "work" / "clips"; OUT.mkdir(parents=True, exist_ok=True)
scenes = json.loads((HERE / "cuts.json").read_text(encoding="utf-8"))["scenes"]

for name, parts in scenes.items():
    if sys.argv[1:] and name not in sys.argv[1:]: continue
    if any(not (ROOT / src).exists() for src, _, _ in parts):
        print(f"{name}: recording missing, skipped"); continue
    args, chain = [], ""
    for i, (src, a, b) in enumerate(parts):
        args += ["-ss", str(a), "-t", str(round(b - a, 3)), "-i", str(ROOT / src)]
        chain += f"[{i}:v]fps=30,scale=1080:2340:flags=lanczos,setsar=1,format=yuv420p[v{i}];"
    chain += "".join(f"[v{i}]" for i in range(len(parts))) + f"concat=n={len(parts)}:v=1:a=0[v]"
    subprocess.run(["ffmpeg", "-y", "-v", "error", *args, "-filter_complex", chain, "-map", "[v]", "-an",
                    "-c:v", "libx264", "-preset", "medium", "-crf", "16", str(OUT / f"{name}.mp4")], check=True)
    print(f"{name}: {sum(b - a for _, a, b in parts):.1f} s from {len(parts)} part(s)")
