#!/usr/bin/env python3
"""Fail when export code carries an Arabic string literal.

Export code is the code that writes what leaves the app: PDF, DXF, Excel and the report wrappers
around them. Every string in it is English, whatever the device language is.

Discovery, not a list
---------------------
An export source is any Kotlin file in a ``src/main`` source set whose file name contains ``pdf``,
``dxf``, ``export`` or ``exporter`` (case-insensitive) or whose path has a directory named
``exporters``. The rule finds 31 files today across ``app/src/main`` and ``core/calculations/src/main``.
A list of nine files had two problems: a new exporter was invisible until somebody remembered to add
it, and a deleted one kept its slot forever.

What this guard cannot see
--------------------------
* Text that arrives through a resource. An export path may call ``context.getString(R.string.x)`` and
  receive the ``values-ar`` string on an Arabic device; that string lives in
  ``app/src/main/res/values-ar/strings.xml``, not in Kotlin. Export paths make seven such lookups
  today. The one that lands inside an exported document is ``R.string.app_name`` in
  ``shared/reporting/PdfGenerator.kt`` (four sites); ``values-ar`` currently gives the same English
  text, so nothing is wrong yet. This guard cannot tell when that changes.
* Test sources. They are not read on purpose: the export tests use Arabic fixtures to prove a
  bilingual input is handled without leaking Arabic into the output.
* Comments. Arabic in a comment is not a violation, and a character literal is not read at all, so
  the Arabic-to-ASCII mapping table in ``FrameDxfBuilder.kt`` stays clean.

Baseline
--------
``tools/guards/no_arabic_baseline.json`` lists files that already carry Arabic string literals. A
violation in a file that is not listed fails the guard, and a listed file that has become clean also
fails, so the baseline can only shrink.

Usage:
    python tools/guards/no_arabic_in_exports.py
Exit status 1 on a new violation, on a baseline file that is clean, or when the discovery rule
matches nothing (a rule that finds no file is broken, not clean).
"""
import json
import re
import sys
from pathlib import Path

ARABIC = re.compile(r"[\u0600-\u06FF]")
EXPORT_NAME = re.compile(r"(?i)(pdf|dxf|export|exporter)")
BASELINE = Path("tools/guards/no_arabic_baseline.json")
SKIP_PARTS = {".git", "build", ".gradle", ".idea", "node_modules"}


def literals(src):
    """Yield (line, text) for every string literal in [src]; comments and char literals are skipped."""
    i, n, line = 0, len(src), 1
    while i < n:
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        if src.startswith("/*", i):
            j = src.find("*/", i + 2)
            end = n if j < 0 else j + 2
            line += src.count("\n", i, end)
            i = end
            continue
        if src.startswith('"""', i):
            j = src.find('"""', i + 3)
            end = n if j < 0 else j
            body = src[i + 3:end]
            yield line, body
            line += body.count("\n")
            i = n if j < 0 else j + 3
            continue
        c = src[i]
        if c == "\n":
            line += 1
            i += 1
            continue
        if c == '"':
            start = line
            i += 1
            buf = []
            while i < n:
                if src[i] == "\\":
                    buf.append(src[i:i + 2])
                    i += 2
                    continue
                if src[i] == '"':
                    i += 1
                    break
                if src[i] == "\n":
                    line += 1
                buf.append(src[i])
                i += 1
            yield start, "".join(buf)
            continue
        if c == "'":
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                    continue
                if src[i] == "'":
                    i += 1
                    break
                if src[i] == "\n":
                    line += 1
                i += 1
            continue
        i += 1


def export_sources(root):
    """Every Kotlin file in a src/main source set that the export rule names."""
    found = []
    for path in root.rglob("*.kt"):
        if SKIP_PARTS & set(path.parts):
            continue
        parts = path.parts
        if not any(parts[k] == "src" and parts[k + 1] == "main" for k in range(len(parts) - 1)):
            continue
        if EXPORT_NAME.search(path.name) or "exporters" in parts:
            found.append(path)
    return sorted(found)


def main():
    root = Path(__file__).resolve().parent.parent.parent
    sources = export_sources(root)
    if not sources:
        print("FAIL: the export discovery rule matched no Kotlin source under src/main.")
        print("A rule that finds nothing is broken, not clean: fix the rule, do not delete the guard.")
        return 1

    violations = {}
    for path in sources:
        rel = path.relative_to(root).as_posix()
        hits = [(line, text.strip()) for line, text in literals(path.read_text(encoding="utf-8", errors="replace"))
                if ARABIC.search(text)]
        if hits:
            violations[rel] = hits

    baseline = set()
    if BASELINE.is_file():
        baseline = set(json.loads(BASELINE.read_text(encoding="utf-8")).get("files", []))

    new = sorted(set(violations) - baseline)
    cleared = sorted(baseline - set(violations))
    failed = bool(new) or bool(cleared)

    for rel in new:
        print(f"FAIL: {rel} carries {len(violations[rel])} Arabic string literal(s) in export code:")
        for line, text in violations[rel]:
            print(f"  Line {line}: {text[:160]}")

    for rel in cleared:
        print(f"FAIL: {rel} is clean now - remove it from {BASELINE.name}, the baseline may only shrink.")

    if not failed:
        print(f"SUCCESS: {len(sources)} export source(s) discovered, no Arabic string literal outside "
              f"the {len(baseline)} baselined file(s).")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
