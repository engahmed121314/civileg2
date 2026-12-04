#!/usr/bin/env python3
"""Launch trace analyzer. Input: a screen recording of a cold start. Output: frames at 10 per second,
frames.csv (index, t_ms, blank, white_fraction, stddev), launch_row.csv (one row in the sweep index
format) and a verdict. Needs ffmpeg and Pillow. It only measures; it fixes nothing.

Rules (stated so the verdict can be audited):
  - frame 0 is the first frame that differs from the first recorded frame (the launcher before the tap).
  - a frame is BLANK when >= 98% of its pixels are near white (all channels >= 240) OR its pixel
    standard deviation is below 3 (a flat fill of any colour).
  - the splash is the first non-blank frame. The app is the last frame of the recording, which must itself
    be non-blank or the case fails as NO_CONTENT.
  - FAIL when a run of more than one consecutive blank frame occurs after the splash and before the end.
"""
import csv, glob, os, subprocess, sys, time
from PIL import Image, ImageStat

def main(video, outdir, case="launch_trace", base_sha="unknown", fps=10):
    os.makedirs(outdir, exist_ok=True)
    for f in glob.glob(os.path.join(outdir, "frame-*.png")): os.remove(f)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", video, "-vf", f"fps={fps}",
                    os.path.join(outdir, "raw-%04d.png")], check=True)
    raws = sorted(glob.glob(os.path.join(outdir, "raw-*.png")))
    if not raws: return fail(outdir, case, base_sha, "no frames extracted from the recording")
    def small(p): return Image.open(p).convert("RGB").resize((90, 160))
    first = small(raws[0])
    def diff(a, b):
        x, y = a.tobytes()[::37], b.tobytes()[::37]
        return sum(abs(p - q) for p, q in zip(x, y)) / max(1, len(x))
    start = 0
    for i, p in enumerate(raws):
        if diff(first, small(p)) > 12: start = i; break
    rows, frames = [], raws[start:]
    for n, p in enumerate(frames):
        im = small(p); px = list(im.getdata())
        white = sum(1 for r, g, b in px if r >= 240 and g >= 240 and b >= 240) / len(px)
        sd = sum(ImageStat.Stat(im).stddev) / 3
        blank = white >= 0.98 or sd < 3
        dst = os.path.join(outdir, f"frame-{n:04d}.png"); os.replace(p, dst)
        rows.append({"index": n, "t_ms": int(n * 1000 / fps), "blank": "yes" if blank else "no",
                     "white_fraction": f"{white:.3f}", "stddev": f"{sd:.1f}", "file": os.path.basename(dst)})
    for p in glob.glob(os.path.join(outdir, "raw-*.png")): os.remove(p)
    with open(os.path.join(outdir, "frames.csv"), "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys())); w.writeheader(); w.writerows(rows)
    flags = [r["blank"] == "yes" for r in rows]
    splash = next((i for i, b in enumerate(flags) if not b), None)
    if splash is None: return verdict(outdir, case, base_sha, rows, "FAIL", "NO_CONTENT", "every frame is blank or white", 0, -1)
    if flags[-1]: return verdict(outdir, case, base_sha, rows, "FAIL", "NO_CONTENT", "the last frame is still blank", 0, splash)
    longest, run, runs, blank_total = 0, 0, [], 0
    for i in range(splash + 1, len(flags)):
        if flags[i]: run += 1; blank_total += 1
        else:
            if run: runs.append(run)
            longest = max(longest, run); run = 0
    longest = max(longest, run)
    ok = longest <= 1
    detail = (f"splash at frame {splash}; {len(runs)} blank gap(s) after it, run lengths {runs} frames "
              f"(x100 ms), {blank_total} blank frame(s) in total, longest consecutive run {longest}")
    verdict(outdir, case, base_sha, rows, "PASS" if ok else "FAIL", "OK" if ok else "BLANK_AFTER_SPLASH", detail, longest, splash)

def verdict(outdir, case, base_sha, rows, status, code, detail, longest, splash):
    first_content = next((r["index"] for r in rows if r["blank"] == "no"), "")
    with open(os.path.join(outdir, "launch_row.csv"), "w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["shard", "case_id", "page_id", "status", "severity", "check", "observed", "frame", "dump", "note"])
        w.writerow(["hubs-launch", case, "launch_trace", "DONE" if status == "PASS" else "FAILED",
                    "" if status == "PASS" else "3-DISPLAY_OR_EXPORT",
                    "" if status == "PASS" else "no more than one consecutive blank/white frame after the splash",
                    f"{code}: {detail}; frames={len(rows)} at 100 ms; first non-blank frame {first_content}",
                    "frames/frame-*.png", "frames.csv",
                    f"base {base_sha}; cold start recorded with screenrecord, sampled at 10 fps"])
    open(os.path.join(outdir, "verdict.txt"), "w").write(f"{status} {code}\n{detail}\nframes={len(rows)}\n")
    print(status, code, detail)
    return 0 if status == "PASS" else 1

def fail(outdir, case, base_sha, why):
    print("FAIL", why); open(os.path.join(outdir, "verdict.txt"), "w").write("FAIL " + why + "\n"); return 2

if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2], *(sys.argv[3:5])))
