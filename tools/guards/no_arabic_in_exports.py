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

# The exception to the /ui/ exclusion: a composable under this path draws the text a sheet carries, so its
# literals are drawn output even though no DXF or PDF API appears in the file. A label composed here reached a
# column drawing with an Arabic half on it while this guard reported every export writer clean, which is why
# the path is discovered rather than left to the API hints.
DRAWING_COMPONENT_PATH = "/ui/compose/components/drawings/"

# A sheet's text is composed before anything writes it: a package builder assembles Primitive.Text into a DrawingScene
# and a renderer writes the scene out. Such a file names no DXF or PDF API and its path says "calculations", so both the
# path hints and the API hints missed it - four files compose sheet text today and this guard read none of them, which
# means a label could lose its Arabic half while the guard reported every writer clean. The primitive is the rule: a
# file that builds sheet text is an export surface wherever it sits.
SHEET_TEXT_HINTS = ("Primitive.Text(", "Primitive.Leader(")

# The DXF character table maps Arabic glyphs to Latin ones; those lines are the mechanism, not output.
# ProfessionalSlabDrawing matches Arabic in the engineer's own input to pick a slab kind; the literal is a
# comparison against data, and nothing from it is drawn.
ALLOWED_LINES = {
    "FrameDxfBuilder.kt": lambda line: "to" in line and "'" in line,
    "ProfessionalSlabDrawing.kt": lambda line: ".contains(" in line,
}


def is_export_writer(path, text):
    lowered = str(path).lower()
    if DRAWING_COMPONENT_PATH in lowered:
        return True
    if any(hint in text for hint in SHEET_TEXT_HINTS):
        return True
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
    """({relative path: text} for every export writer, how many Kotlin files were read).

    The count is of files read, not of writers found, and the difference is the whole point: a tree
    with no export writer in it is a finding - the discovery ran and found none - while a scan that
    opened no file at all is a silence, and only the second is a failure.
    """
    found = {}
    read = 0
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
            read += 1
            if is_export_writer(path, text):
                found[rel] = text
    return found, read


def main(argv=None):
    """Check the export writers under `--root`, or under the repository this file lives in.

    `--root` is the way the guard is pointed at a tree that is not its own. Without it the root is
    read off __file__ and cannot be moved, so the one thing nobody could ask this guard was what it
    does with a tree that holds nothing - and what it did was print "Checked 0 export writer(s)" and
    "SUCCESS", which is the green that a renamed folder leaves behind.
    """
    argv = list(sys.argv[1:] if argv is None else argv)
    repo_root = pathlib.Path(__file__).resolve().parent.parent.parent
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("usage: --root takes the path of the repository to read")
            return 2
        repo_root = pathlib.Path(argv[i + 1]).resolve()
        del argv[i:i + 2]

    # A tree that is not there, and a tree that is there but holds nothing this guard reads, are the
    # same silence: say which, and fail. Both are checked before anything is reported as clean.
    gone = [str(repo_root / r) for r in SOURCE_ROOTS if not (repo_root / r).is_dir()]
    if gone:
        for path in gone:
            print("ROOT %s: no such directory - the scan would cover nothing there" % path)
        return 1

    files, read = discover(repo_root)
    if read == 0:
        print("SCAN 0 Kotlin file(s) read under %s - a guard that read nothing is not a guard that found nothing"
              % repo_root)
        return 1

    total = 0
    for rel_path, text in files.items():
        violations = check_text(rel_path, text)
        if violations:
            print(f"FAIL: {rel_path} contains {len(violations)} Arabic string literal line(s):")
            for line_no, content in violations:
                print(f"  Line {line_no}: {content}")
            total += len(violations)

    print(f"Checked {len(files)} export writer(s) of {read} Kotlin file(s) read, "
          f"discovered by path and by the output API they use:")
    for rel_path in files:
        print(f"  {rel_path}")
    if total == 0:
        print("SUCCESS: All export code paths are English-only. Zero Arabic string literals found.")
        return 0
    print(f"\nTOTAL VIOLATIONS: {total}")
    return 1


if __name__ == "__main__":
    sys.exit(main())
