#!/usr/bin/env python3
"""A guard that examined nothing must not report OK.

Each directory-walking guard is run in an empty directory, and with one of its
roots missing, and must exit 2 with a message. Each is also run against a
minimal tree that has something to examine, and must exit 0, so the refusal is
shown to be about the empty tree and not a guard that always fails.

If you add a guard that walks files, add it here: copy one case.
Run: python3 tools/guards/test_guards_refuse_empty_tree.py
"""
import subprocess, sys, tempfile
from pathlib import Path

GUARDS = Path(__file__).resolve().parent

def run(guard, cwd, *args):
    p = subprocess.run([sys.executable, str(GUARDS / guard), *args], cwd=cwd,
                       capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr

def touch(root, rel, text="class A\n"):
    f = Path(root) / rel
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(text, encoding="utf-8")

failures = []
def check(name, ok):
    print(("ok   " if ok else "FAIL ") + name)
    if not ok:
        failures.append(name)

APP_ENG = "app/src/main/java/com/civileg/app/domain/calculations/E.kt"
CORE_ENG = "core/calculations/src/main/kotlin/E.kt"

# no_duplicate_engines
with tempfile.TemporaryDirectory() as d:
    c, out = run("no_duplicate_engines.py", d)
    check("no_duplicate_engines: empty tree exits 2 (absent roots)", c == 2 and "no .kt files" in out)
with tempfile.TemporaryDirectory() as d:
    touch(d, CORE_ENG)
    c, _ = run("no_duplicate_engines.py", d)
    check("no_duplicate_engines: app root absent exits 2", c == 2)
with tempfile.TemporaryDirectory() as d:
    touch(d, APP_ENG, "class OnlyInApp\n")
    touch(d, CORE_ENG, "class OnlyInCore\n")
    c, _ = run("no_duplicate_engines.py", d)
    check("no_duplicate_engines: both roots populated, no dupes exits 0", c == 0)

# no_page_citations
ROOTS = ["app/src/main/A.kt", "app/src/test/A.kt", "core/calculations/src/main/A.kt"]
with tempfile.TemporaryDirectory() as d:
    c, out = run("no_page_citations.py", d)
    check("no_page_citations: empty tree exits 2", c == 2 and "no source files" in out)
with tempfile.TemporaryDirectory() as d:
    for r in ROOTS[:2]:
        touch(d, r)
    c, _ = run("no_page_citations.py", d)
    check("no_page_citations: one root absent exits 2", c == 2)
with tempfile.TemporaryDirectory() as d:
    for r in ROOTS:
        touch(d, r)
    c, _ = run("no_page_citations.py", d)
    check("no_page_citations: all roots populated, clean exits 0", c == 0)

# contrast_check
with tempfile.TemporaryDirectory() as d:
    c, out = run("contrast_check.py", d, d)
    check("contrast_check: empty tree exits 2 with a message, not a traceback",
          c == 2 and "Traceback" not in out and "missing" in out)

sys.exit(1 if failures else 0)
