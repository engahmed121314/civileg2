#!/usr/bin/env python3
"""The sheet gate: judge every DXF and PDF a page produced, and fail a page that owes a sheet and produced neither.

Why this is its own step: the overlap check used to be the last block of the PDF step, so a page whose
contract line owes no 02-report.pdf was never judged - its DXF was never read. A page that owes no
report still owes a drawing, and the sheet questions (notes on notes, notes on the drawing, the
schedule's total row on a bar row) are asked of a DXF by the same checker. And a page that owes a sheet
but produced neither file passed as "not-run": the excuse for the missing PDF was the page's own
report_control=absent, which says nothing about the drawing the page also owes.

What it reads: the page's line in tools/ci/page-artifact-contract.txt, and every non-empty *.pdf and
*.dxf in the artifact folder. All of them go to check-sheet-overlaps.py in one call, which reads a PDF
through pdftotext and a DXF directly, and returns 0 clean, 1 text stacked on text, 2 a file it could not
read. Reading every file, not just the two the old code named, is the point: a page that writes two
PDFs or an extra DXF has every sheet judged, not the first pair that happens to exist.

Exit codes:
  0  every produced file is clean; or the page owes no sheet and produced none; or an overlap was found
     on a page whose sheet is not a tracked claim (reported, not part of that page's verdict)
  1  text stacked on text on a tracked page (--tracked, default: footing)
  2  the checker could not read a file, or returned a code that is not a verdict
  5  the sheet questions went unanswered: the checker is missing, or the page owes a sheet and produced
     neither a PDF nor a DXF
  6  what the page owes was never declared: the contract is missing, has no line for this page, or says
     NONE

Usage:
    python3 tools/ci/sheet-gate.py --page footing --dir app/build/page-artifacts/footing
    python3 tools/ci/sheet-gate.py --self-test
"""
import argparse
import os
import subprocess
import sys
import tempfile
from pathlib import Path

# The two files that make a page's line owe a sheet. Both are drawn text, and both are what the
# checker reads; a page whose line names neither owes no sheet.
SHEET_FILES = ("02-report.pdf", "03-drawing.dxf")


def contract_files(page, contract):
    """The files the page owes, from its line; None when undeclared (missing file, no line, NONE)."""
    if not contract.is_file():
        return None
    text = contract.read_text(encoding="utf-8", errors="replace").splitlines()
    for line in text:
        parts = line.split()
        if parts and parts[0] == page:
            files = parts[1:]
            if not files or files == ["NONE"]:
                return None
            return files
    return None


def produced_sheets(directory):
    """Every non-empty PDF and DXF the page produced, in a stable order.

    An empty file is not a produced sheet: the old existence test (-s) already said so for the two
    named files, and a page that wrote a zero-byte PDF has no sheet to judge.
    """
    if not directory.is_dir():
        return []
    out = []
    for p in directory.iterdir():
        if p.is_file() and p.suffix.lower() in (".pdf", ".dxf") and p.stat().st_size > 0:
            out.append(p)
    return sorted(out, key=lambda p: p.name)


def judge(page, directory, contract, checker, tracked):
    files = contract_files(page, contract)
    if files is None:
        print(f"page {page}: what it owes was never declared in {contract}: an undeclared page cannot be judged")
        return 6
    owes_sheet = any(f in SHEET_FILES for f in files)
    produced = produced_sheets(directory)
    print(f"sheet gate: page={page} owes_sheet={'yes' if owes_sheet else 'no'} "
          f"tracked={'yes' if page in tracked else 'no'}")
    if produced:
        print("produced: " + " ".join(p.name for p in produced))
    else:
        print("produced: none")
    if not produced:
        if owes_sheet:
            owed = " and ".join(f for f in SHEET_FILES if f in files)
            print(f"page {page} owes a sheet ({owed}) and produced neither a PDF nor a DXF: nothing could be judged")
            return 5
        print(f"page {page} owes no sheet and produced none: nothing to judge")
        return 0
    if not checker.is_file():
        print(f"the sheet checker {checker} is missing: the produced files were not read")
        return 5
    cmd = [sys.executable, str(checker)] if checker.suffix.lower() == ".py" else [str(checker)]
    r = subprocess.run(cmd + [str(p) for p in produced], capture_output=True, text=True)
    for line in (r.stdout or "").splitlines():
        print(line)
    if (r.stderr or "").strip():
        print(r.stderr.strip())
    if r.returncode == 0:
        return 0
    if r.returncode == 1:
        if page in tracked:
            print(f"page {page}: text stacked on text: its sheet is a tracked claim, so this is its verdict")
            return 1
        print(f"page {page}: text stacked on text, reported; its sheet is not a tracked claim, so it is not part of this page's verdict")
        return 0
    if r.returncode == 2:
        print("the checker could not read a file (exit 2): a sheet nobody read is not a clean sheet")
        return 2
    print(f"the checker exited {r.returncode}, which is not a verdict (0 clean, 1 text stacked on text, 2 a file could not be read)")
    return 2


def _self_test():
    """Fixtures written here, so the gate's decisions are proven without a device or a build."""
    import contextlib
    import io
    ok = True

    def run(page, files, fake_code=0):
        with tempfile.TemporaryDirectory() as td:
            td = Path(td)
            contract = td / "contract.txt"
            contract.write_text(
                "tracked_page 01-page.png 02-report.pdf 03-drawing.dxf\n"
                "dxf_only_page 01-page.png 03-drawing.dxf\n"
                "no_sheet_page 01-page.png 01-page.txt\n"
                "none_page NONE\n", encoding="utf-8")
            checker = td / "fake_checker.py"
            checker.write_text(
                "import os, sys\n"
                "print('fake checker read: ' + ' '.join(os.path.basename(p) for p in sys.argv[1:]))\n"
                "sys.exit(int(os.environ.get('FAKE_CODE', '0')))\n", encoding="utf-8")
            out = td / "out"
            out.mkdir()
            for name, size in files:
                (out / name).write_bytes(b"x" * size)
            old = os.environ.get("FAKE_CODE")
            os.environ["FAKE_CODE"] = str(fake_code)
            buf = io.StringIO()
            try:
                with contextlib.redirect_stdout(buf):
                    code = judge(page, out, contract, checker, ["tracked_page"])
            finally:
                if old is None:
                    os.environ.pop("FAKE_CODE", None)
                else:
                    os.environ["FAKE_CODE"] = old
            return code, buf.getvalue()

    cases = [
        # (name, page, files, fake checker code, wanted gate code, substrings the output must carry)
        ("dxf alone is judged", "tracked_page", [("03-drawing.dxf", 10)], 0, 0, ["03-drawing.dxf"]),
        ("every file is passed", "tracked_page", [("02-report.pdf", 10), ("03-drawing.dxf", 10), ("09-extra.dxf", 10)], 0, 0,
         ["02-report.pdf", "03-drawing.dxf", "09-extra.dxf"]),
        ("owes a sheet and produced neither", "tracked_page", [], 0, 5, ["produced neither"]),
        ("an empty file is not produced", "tracked_page", [("02-report.pdf", 0)], 0, 5, ["produced neither"]),
        ("owes no sheet and produced none", "no_sheet_page", [], 1, 0, ["nothing to judge"]),
        ("owes no sheet but a DXF is read anyway", "no_sheet_page", [("03-drawing.dxf", 10)], 0, 0, ["03-drawing.dxf"]),
        ("overlap on a tracked page is the verdict", "tracked_page", [("03-drawing.dxf", 10)], 1, 1, ["tracked claim"]),
        ("overlap off the tracked list is reported only", "no_sheet_page", [("03-drawing.dxf", 10)], 1, 0,
         ["not part of this page's verdict"]),
        ("a file nobody could read fails", "tracked_page", [("03-drawing.dxf", 10)], 2, 2, ["nobody read"]),
        ("not a verdict fails", "tracked_page", [("03-drawing.dxf", 10)], 7, 2, ["not a verdict"]),
        ("NONE is undeclared", "none_page", [], 0, 6, ["never declared"]),
        ("no line is undeclared", "unknown_page", [], 0, 6, ["never declared"]),
    ]
    for name, page, files, fake_code, want, must in cases:
        got, text = run(page, files, fake_code)
        missing = [s for s in must if s not in text]
        status = "ok" if got == want and not missing else "FAIL"
        if status == "FAIL":
            ok = False
        print(f"self-test {name}: {status} (gate={got}, wanted {want}"
              + (f", output missing {missing}" if missing else "") + ")")
    print("self-test: " + ("all cases as expected" if ok else "a case did not behave"))
    return 0 if ok else 1


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--page")
    ap.add_argument("--dir")
    ap.add_argument("--contract", default="tools/ci/page-artifact-contract.txt")
    ap.add_argument("--checker", default="tools/ci/check-sheet-overlaps.py")
    ap.add_argument("--tracked", default="footing",
                    help="pages whose sheet is a tracked claim, space separated (default: footing)")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args(argv)
    if a.self_test:
        return _self_test()
    if not a.page or not a.dir:
        ap.error("--page and --dir are required (or --self-test)")
    return judge(a.page, Path(a.dir), Path(a.contract), Path(a.checker), a.tracked.split())


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
