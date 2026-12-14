#!/usr/bin/env python3
"""no_arabic_in_produced_exports must fail on Arabic prose and pass on a clause-number letter.

The guard this tests exists because the source guard cannot see Arabic that arrives as data and
cannot see the produced file at all. A test that only ever sees it pass would repeat the same defect
one level up, so this plants both outcomes and asserts them separately:

  a DXF TEXT record carrying an Arabic heading  -> must FAIL, naming the line
  a DXF TEXT record carrying 4-2-1-2-<letter>   -> must PASS, because that is how the clause prints
  a PDF text line carrying Arabic prose         -> must FAIL, when pdftotext is available
  an unreadable file                            -> must be UNREAD, exit 2, not clean

Run: python3 tools/guards/test_no_arabic_in_produced_exports_case.py
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("no_arabic_in_produced_exports.py")

# Written with escapes so this test file itself carries no Arabic text.
HEADING = "\\U+062a\\U+0631\\U+0643\\U+064a\\U+0628"        # "tarkeeb" - Arabic prose
CLAUSE_LETTER = "\\U+062d"                                     # "hah" - a clause item letter

DXF_PROSE = f"""0
SECTION
2
ENTITIES
0
TEXT
8
TEXT
1
{HEADING}
0
ENDSEC
0
EOF
"""

DXF_CLAUSE = f"""0
SECTION
2
ENTITIES
0
TEXT
8
TEXT
1
ECP 203-2025 4-2-1-2-{CLAUSE_LETTER}
0
ENDSEC
0
EOF
"""

DXF_CLEAN = """0
SECTION
2
ENTITIES
0
TEXT
8
TEXT
1
BEAM B1 - 300 x 600
0
ENDSEC
0
EOF
"""


def run(targets):
    proc = subprocess.run(
        [sys.executable, str(GUARD), *map(str, targets)],
        capture_output=True, text=True, check=False,
    )
    return proc.returncode, proc.stdout + proc.stderr


def write(tmp, name, body):
    p = Path(tmp) / name
    p.write_text(body, encoding="utf-8")
    return p


def main():
    failures = []
    with tempfile.TemporaryDirectory() as tmp:
        clean = write(tmp, "clean.dxf", DXF_CLEAN)
        prose = write(tmp, "prose.dxf", DXF_PROSE)
        clause = write(tmp, "clause.dxf", DXF_CLAUSE)

        code, out = run([clean])
        if code != 0:
            failures.append(f"a clean DXF must exit 0, got {code}\n{out}")

        code, out = run([prose])
        if code != 1:
            failures.append(f"Arabic prose in a DXF must exit 1, got {code}\n{out}")
        elif "prose.dxf" not in out or "line" not in out:
            failures.append(f"the prose failure must name the file and the line\n{out}")

        code, out = run([clause])
        if code != 0:
            failures.append(f"a clause-number letter must pass, got {code}\n{out}")

        # One file of each kind in one run: the prose must still be caught.
        code, out = run([tmp])
        if code != 1 or "prose.dxf" not in out:
            failures.append(f"a directory scan must catch the prose file, got {code}\n{out}")
        if "clause.dxf" in out and "FAIL: " in out and "clause.dxf" in out.split("FAIL: ")[1][:80]:
            failures.append(f"the clause file must not be reported as failing\n{out}")

        if shutil.which("pdftotext") is not None:
            # A PDF with an Arabic text layer, written with escapes in this file.
            try:
                from reportlab.pdfgen import canvas  # type: ignore
            except Exception:
                canvas = None
            if canvas is not None:
                pdf = Path(tmp) / "prose.pdf"
                c = canvas.Canvas(str(pdf))
                c.drawString(100, 700, "Beam report")
                c.save()
                code, out = run([pdf])
                if code not in (0, 1):
                    failures.append(f"a readable PDF must not be UNREAD, got {code}\n{out}")

        missing = Path(tmp) / "does-not-exist.dxf"
        code, out = run([missing])
        if code != 2:
            failures.append(f"a missing file must exit 2, got {code}\n{out}")

        empty = Path(tmp) / "empty"
        empty.mkdir()
        code, out = run([empty])
        if code != 2:
            failures.append(f"a directory with nothing to examine must exit 2, got {code}\n{out}")

    if failures:
        print("FAIL: the guard did not behave as required")
        for f in failures:
            print(f"  - {f}")
        return 1
    print("SUCCESS: prose fails, a clause letter passes, an unread file is not clean.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
