#!/usr/bin/env python3
"""Fail when an export writer carries an Arabic string literal.

The writers are discovered, not listed. A file is checked when its path or its name identifies it as
part of an export surface (pdf, dxf, exporters, reporting) and it actually writes output, which is
what the export APIs in this repository look like. Adding an exporter therefore covers it the day it
lands, instead of the day someone remembers to add a path to a list - which is how nine files came to
stand in for every export path in the app.

What is deliberately not a writer: a view model or a screen. Those call an exporter and hold UI text,
including the bilingual report titles they hand over, and checking them here would turn a guard about
printed output into a guard about the interface. They are excluded by package, not by name.

Two things are allowed. Test sources, because a test may legitimately name Arabic to prove the guard
works. And the DXF character-mapping table in FrameDxfBuilder, where the Arabic characters are the
input to a translation rather than text printed to a user.
"""
import json
import sys
import re
import pathlib

ARABIC_RE = re.compile(r'[\u0600-\u06FF]')

SOURCE_ROOTS = ["app/src/main/java", "core"]

# Path or file name has to say what it is: an output surface.
PATH_HINTS = ("pdf", "dxf", "exporters", "/reporting/", "report")

# ...and it has to write: one of the output APIs this repository emits through.
OUTPUT_API_HINTS = (
    "android.graphics.pdf", "PdfDocument", "PdfRenderer", "PdfTextSegmenter",
    "DxfWriter", "DxfExporter", "DxfBuilder", "DxfPrimitiveSink", "DxfRenderer",
)

# Callers and interface code, not writers.
CALLER_PATH_HINTS = ("/viewmodel/", "/ui/")

# The DXF character table maps Arabic glyphs to Latin ones; those lines are the mechanism, not output.
ALLOWED_LINES = {"FrameDxfBuilder.kt": lambda line: "to" in line and "'" in line}


def is_export_writer(path, text):
    lowered = str(path).lower()
    if any(hint in lowered for hint in CALLER_PATH_HINTS):
        return False
    named_as_output = any(hint in lowered for hint in PATH_HINTS)
    writes_output = any(hint in text for hint in OUTPUT_API_HINTS)
    # The reporting stack composes pages and delegates the writing, so its path is what identifies it.
    return named_as_output and (writes_output or "/reporting/" in lowered)


def check_text(path, text):
    violations = []
    allow = ALLOWED_LINES.get(pathlib.Path(path).name)
    for idx, line in enumerate(text.splitlines(), 1):
        stripped = line.strip()
        if stripped.startswith("//") or stripped.startswith("*") or stripped.startswith("/*"):
            continue
        if allow is not None and allow(line):
            continue
        if ARABIC_RE.search(line):
            violations.append((idx, stripped))
    return violations


def discover(repo_root):
    found = {}
    for root in SOURCE_ROOTS:
        base = repo_root / root
        if not base.is_dir():
            continue
        for path in sorted(base.rglob("*.kt")):
            rel = path.relative_to(repo_root).as_posix()
            if "/test/" in rel or "/androidTest/" in rel:
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except (UnicodeDecodeError, OSError):
                continue
            if is_export_writer(path, text):
                found[rel] = text
    return found


FLOOR_FILE = pathlib.Path(__file__).with_name("export_writers_floor.json")

# What a checkout of this repository has and a throwaway tree a test built does not.
REPO_MARKERS = ("settings.gradle.kts", "app/build.gradle.kts")


def writer_floor(repo_root):
    """The fewest writers this guard must find, or None when the floor does not apply.

    A floor and not an exact count: adding a writer must not redden this. A writer disappearing
    from the selection is the failure worth catching, because it is silent - the guard passes,
    and the only thing that changed is a number nobody is reading.

    A missing floor file is only allowed where the floor does not apply - a throwaway tree a test
    built. On this repository the floor is required: deleting the file would otherwise turn the
    tripwire off and leave the guard green, which is the same silent pass one step removed.
    """
    try:
        return int(json.loads(FLOOR_FILE.read_text(encoding="utf-8"))["writers"])
    except (OSError, ValueError, KeyError, TypeError):
        pass
    if any((repo_root / marker).exists() for marker in REPO_MARKERS):
        print(f"FAIL: export writer floor file is missing ({FLOOR_FILE.name}).")
        print("Without it this guard cannot tell that a writer stopped being discovered, so it "
              "would pass while a PDF path went unchecked.")
        sys.exit(1)
    return None


def main():
    repo_root = pathlib.Path(__file__).resolve().parent.parent.parent
    files = discover(repo_root)
    total = 0
    for rel_path, text in files.items():
        violations = check_text(rel_path, text)
        if violations:
            print(f"FAIL: {rel_path} contains {len(violations)} Arabic string literal line(s):")
            for line_no, content in violations:
                print(f"  Line {line_no}: {content}")
            total += len(violations)

    floor = writer_floor(repo_root)
    if floor is not None and len(files) < floor:
        print(f"FAIL: checked {len(files)} export writer(s), below the floor of {floor}.")
        print("A writer missing from the selection means a file moved out of the hint list or into an "
              "excluded directory, and either way a PDF path is now unchecked.")
        sys.exit(1)

    print(f"Checked {len(files)} export writer(s), discovered by path and by the output API they use:")
    for rel_path in files:
        print(f"  {rel_path}")
    if total == 0:
        print("SUCCESS: All export code paths are English-only. Zero Arabic string literals found.")
        sys.exit(0)
    print(f"\nTOTAL VIOLATIONS: {total}")
    sys.exit(1)


if __name__ == "__main__":
    main()
