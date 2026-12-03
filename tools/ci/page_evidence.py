#!/usr/bin/env python3
"""Check the per-page device evidence against docs/page-evidence.json and write an index.

Usage: page_evidence.py SAMPLES_DIR OUT_DIR [--run-id ID]
Writes OUT_DIR/INDEX.md and OUT_DIR/index.json, plus one <page>/<n>-change-diff.txt per
input-change pair (lines only in the before dump, lines only in the after dump).
Appends the table to $GITHUB_STEP_SUMMARY when set.
Exit 1 when a page with status "active" lacks a mapped file, or a mapped input change is
empty (before and after dumps identical). Pending and none pages are reported, never failing.
"""
import json, os, re, subprocess, shutil, sys, pathlib

def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    run_id = os.environ.get("GITHUB_RUN_ID", "local")
    if "--run-id" in sys.argv:
        run_id = sys.argv[sys.argv.index("--run-id") + 1]
        args = [a for a in args if a != run_id]
    samples, out = pathlib.Path(args[0]), pathlib.Path(args[1])
    reg = json.load(open(pathlib.Path(__file__).resolve().parents[2] / "docs/page-evidence.json"))["pages"]
    out.mkdir(parents=True, exist_ok=True)
    rows, report, fail = [], {}, False

    def ok(p, f):
        q = p / f
        return q.is_file() and q.stat().st_size > 0

    for page, e in reg.items():
        d = samples / page
        missing, have = [], []
        for case, c in e["cases"].items():
            for kind in ("frame", "dump", "pdf"):
                for f in c.get(kind, []):
                    (have if ok(d, f) else missing).append(f)
        norm = lambda t: re.sub(r"\s+", "", t)
        def text_of(f):
            q = d / f
            return q.read_text(errors="replace") if q.is_file() else ""
        def pdf_text(f):
            q = d / f
            if not (q.is_file() and shutil.which("pdftotext")): return None
            (out / page).mkdir(exist_ok=True)
            subprocess.run(["pdftotext", "-layout", str(q), str(out / page / (f + ".txt"))], stderr=subprocess.DEVNULL)
            if shutil.which("pdftoppm"):
                subprocess.run(["pdftoppm", "-r", "80", "-png", str(q), str(out / page / (f + "-page"))], stderr=subprocess.DEVNULL)
            t = out / page / (f + ".txt")
            return t.read_text(errors="replace") if t.is_file() else None
        mism = []
        for case, c in e["cases"].items():
            dt = "".join(text_of(f) for f in c.get("dump", []))
            present = [f for f in c.get("dump", []) if ok(d, f)]
            if present:  # a missing dump is reported once as MISSING, never as a content mismatch
                for x in c.get("expect", []):
                    if norm(x) not in norm(dt): mism.append(f"{case}: expected text not in dump: {x}")
                for x in c.get("forbid", []) + e.get("forbid", []):
                    if x in dt: mism.append(f"{case}: forbidden text present: {x}")
            pt = "".join(filter(None, (pdf_text(f) for f in c.get("pdf", []))))
            if c.get("pdf_expect") or c.get("pdf_forbid"):
                if not pt and any(ok(d, f) for f in c.get("pdf", [])): mism.append(f"{case}: PDF text unavailable")
                for x in c.get("pdf_expect", []):
                    if pt and norm(x) not in norm(pt): mism.append(f"{case}: expected text not in PDF: {x}")
                for x in c.get("pdf_forbid", []):
                    if pt and norm(x) in norm(pt): mism.append(f"{case}: forbidden text in PDF: {x}")
        if mism: (out / page).mkdir(exist_ok=True); (out / page / "expectation-mismatches.txt").write_text("\n".join(mism) + "\n")
        changes = []
        for i, ch in enumerate(e["input_change"], 1):
            b, a = d / ch["before"], d / ch["after"]
            state = "MISSING"
            if ok(d, ch["before"]) and ok(d, ch["after"]):
                bl = b.read_text(errors="replace").splitlines(); al = a.read_text(errors="replace").splitlines()
                only_b = [x for x in bl if x not in set(al)]; only_a = [x for x in al if x not in set(bl)]
                (out / page).mkdir(exist_ok=True)
                (out / page / f"change{i}-diff.txt").write_text(
                    f"{ch['field']}: {ch['from']} -> {ch['to']}\n\n--- only before ({ch['before']})\n" + "\n".join(only_b) +
                    f"\n\n+++ only after ({ch['after']})\n" + "\n".join(only_a) + "\n")
                state = "CHANGED" if (only_b or only_a) else "NO-EFFECT"
            for f in ch.get("frames", []):
                if not ok(d, f): state = "MISSING" if state != "NO-EFFECT" else state; missing.append(f)
            changes.append(state)
        if (d / "failures.txt").is_file(): fl = (d / "failures.txt").read_text().strip()
        elif e.get("failures_file") is False: fl = "none"  # test has no SampleKit; an assertion failure fails the instrumentation run itself
        else: fl = "no failures.txt"
        bad = bool(missing) or bool(mism) or any(s != "CHANGED" for s in changes) or fl not in ("none",)
        if e["status"] == "active" and bad: fail = True
        verdict = "OK" if (not bad and e["cases"]) else (e["status"].upper() if bad else "NO-CASE")
        rows.append((page, e["title"], e["status"], len(have), len(missing), len(mism), ",".join(changes) or "-", (fl.splitlines() or [""])[0][:60] + (" (no failures.txt: asserts in-test)" if e.get("failures_file") is False and not (d / "failures.txt").is_file() else ""), verdict))
        report[page] = {"status": e["status"], "present": have, "missing": missing, "mismatches": mism, "input_change": changes, "failures": fl, "verdict": verdict}

    md = [f"# Page evidence, run {run_id}", "",
          "Cite as: run id + artifact `actual-drawing-samples` + `<page>/<file>`. Map: docs/PAGE_EVIDENCE.md.", "",
          "| page | title | status | files present | files missing | mismatches | input change | failures.txt | verdict |", "|---|---|---|---|---|---|---|---|---|"]
    md += ["| " + " | ".join(str(x) for x in r) + " |" for r in rows]
    (out / "INDEX.md").write_text("\n".join(md) + "\n")
    json.dump({"run_id": run_id, "pages": report}, open(out / "index.json", "w"), indent=2)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        open(os.environ["GITHUB_STEP_SUMMARY"], "a").write("\n".join(md) + "\n")
    print("\n".join(md))
    return 1 if fail else 0

sys.exit(main())
