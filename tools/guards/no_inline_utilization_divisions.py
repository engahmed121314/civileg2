#!/usr/bin/env python3
"""Guard: the count of inline utilization divisions only ever falls.

What this is for. Across domain/calculations a utilization is computed inline, in
place, as a division: `val flexUtil = m / mr`. Some of those guard the divisor,
some fall back to `else 2.0`, and some floor the divisor with coerceAtLeast. They
are the places where a division by zero, or a quiet 2.0, decides a verdict, and
they are being repaired engine by engine. This guard does not repair anything and
does not want them all fixed at once: it counts them, records the count, and fails
CI when the count grows. The count is a baseline to shrink, not a target.

The counting rule, stated exactly, because two earlier hand counts of this family
disagreed:

  A SITE is one `val` or `var` declaration whose name contains "util"
  (case-insensitive, so util, Util, utilisation, axialUtilization, minThkUtil)
  whose initializer contains a division operator.

  - The initializer is the text after the `=` of that declaration, extended onto
    the following lines until its brackets balance (at most six lines), because a
    utilization is often written as `if (...) {` or `max(` on one line with the
    division on the next.
  - A `/` inside a string literal is not a division. A `//` starts a comment and
    ends the declaration's text there; `/* */` blocks are stripped first.
  - Comments are not counted at all: a commented-out division is not a site.
  - A declaration with no `=` on it and none on the following lines is not a site.

  What it deliberately does not count: a utilization assembled from other
  utilizations (`listOf(flexUtil, shearUtil)`), a ratio whose name does not
  contain "util", and a division written outside a val/var initializer (inside a
  return expression or an argument). Those are a different sweep with a different
  number; folding them in here would make this count mean two things at once.

The recorded count lives in utilization_division_baseline.json as a count per file.
The guard fails when a file not in the baseline has a site, when a file's count
rises above its baseline, and when a file's count falls below it - a fall is a
repair that landed and has to be recorded, so the baseline tracks the work instead
of drifting behind it. Run with --write-baseline after a repair.

Current master, measured by this guard: 90 sites in 40 files. Of those, 33 carry
an `else 2.0` fallback.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASELINE = Path(__file__).with_name("utilization_division_baseline.json")

def scan_dirs(root=None):
    """The two trees this guard reads, under `root` - the repository this file lives in by default.

    `root` is the way the guard is pointed at a tree that is not its own, which is what makes the
    empty-tree case a test rather than a claim: with the constant baked in at import there is no
    argument that moves it, so nothing could ever show what it does with a tree that holds nothing.
    """
    base = Path(root) if root else ROOT
    return [
        base / "app" / "src" / "main" / "java" / "com" / "civileg" / "app" / "domain" / "calculations",
        base / "core" / "calculations" / "src" / "main",
    ]


SCAN_DIRS = scan_dirs()

DECL = re.compile(r"\b(val|var)\s+([A-Za-z_]\w*)")
MAX_CONTINUATION = 6


def _skip_char(text, i):
    """Index just past the Kotlin char literal that opens at text[i].

    A char literal may hold a quote - s.contains('"') is ordinary Kotlin - and a scanner that reads that
    quote as the start of a string swallows everything after it on the line. Two guards were blind to real
    code because of this: a string after s.contains('"') was never read, and a constructor argument list
    holding one was never closed. The same helper exists in note_rule_coverage.py, which learned it first.
    """
    n = len(text)
    j = i + 1
    if j < n and text[j] == "\\":
        j += 2
    else:
        j += 1
    while j < n and text[j] != "'":
        j += 1
    return min(j + 1, n)


def strip_block_comments(text: str) -> str:
    """Remove /* ... */ blocks, keeping line structure so line numbers still mean something."""
    return re.sub(r"/\*.*?\*/", lambda m: "\n" * m.group(0).count("\n"), text, flags=re.S)


def strip_line_comment(line: str) -> str:
    """Everything before a // that is not inside a string literal."""
    out = []
    i, n, in_string = 0, len(line), False
    while i < n:
        c = line[i]
        two = line[i:i + 2]
        if in_string:
            if c == "\\" and i + 1 < n:
                out.append(line[i:i + 2])
                i += 2
                continue
            if c == '"':
                in_string = False
            out.append(c)
            i += 1
            continue
        if two == "//":
            break
        if c == "'" and i + 1 < n and line[i + 1] != "'":
            # A char literal holding a quote must not open a string: if it does, the // after it reads as
            # code and the comment it starts is scanned as if it were an expression.
            j = _skip_char(line, i)
            out.append(line[i:j])
            i = j
            continue
        if c == '"':
            in_string = True
        out.append(c)
        i += 1
    return "".join(out)


def divides(expression: str) -> bool:
    """True when a / appears as an operator, not inside a string and not as a comment."""
    i, n, in_string = 0, len(expression), False
    while i < n:
        c = expression[i]
        if in_string:
            if c == "\\":
                i += 2
                continue
            if c == '"':
                in_string = False
            i += 1
            continue
        if c == '"':
            in_string = True
            i += 1
            continue
        if c == "'" and i + 1 < n and expression[i + 1] != "'":
            # A slash inside a char literal - c == '/' - is not a division.
            i = _skip_char(expression, i)
            continue
        if c == "/" and not (i + 1 < n and expression[i + 1] in "/*"):
            return True
        i += 1
    return False


def balanced(text: str) -> bool:
    depth = 0
    for c in text:
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
    return depth <= 0


def sites_in_source(text: str):
    """(line number, name, initializer) for every utilization division in this source."""
    lines = strip_block_comments(text).splitlines()
    found = []
    for index, raw in enumerate(lines):
        code = strip_line_comment(raw)
        for match in DECL.finditer(code):
            name = match.group(2)
            if "util" not in name.lower():
                continue
            chunk = code[match.start():]
            end = index
            while True:
                after_equals = chunk.split("=", 1)[1] if "=" in chunk else ""
                if "=" in chunk and balanced(after_equals):
                    break
                if end + 1 >= len(lines) or end - index >= MAX_CONTINUATION:
                    break
                end += 1
                chunk += " " + strip_line_comment(lines[end])
            initializer = chunk.split("=", 1)[1] if "=" in chunk else ""
            if initializer and divides(initializer):
                found.append((index + 1, name, initializer.strip()))
    return found


def collect(root=None):
    """{relative path: [(line, name, initializer)]}, and how many files were read and which trees were gone.

    The count and the missing list are returned, not inferred: a guard that reports "none new" has to
    be able to say how many files it read to say it, and a tree that is not there has to be named
    rather than skipped - `continue` on a missing base is how a moved folder turns the check off and
    leaves the green behind.
    """
    base_root = Path(root) if root else ROOT
    found = {}
    scanned = 0
    missing = []
    for base in scan_dirs(root):
        if not base.is_dir():
            missing.append(str(base))
            continue
        for path in sorted(base.rglob("*.kt")):
            if "build" in path.parts:
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except (UnicodeDecodeError, OSError):
                continue
            scanned += 1
            hits = sites_in_source(text)
            if hits:
                found[str(path.relative_to(base_root))] = hits
    return found, scanned, missing


def load_baseline():
    if not BASELINE.exists():
        return {}
    return json.loads(BASELINE.read_text(encoding="utf-8"))


def main(argv):
    root = None
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("usage: --root takes the path of the repository to read")
            return 2
        root = argv[i + 1]
        del argv[i:i + 2]

    found, scanned, missing = collect(root)
    counts = {path: len(hits) for path, hits in found.items()}
    total = sum(counts.values())

    # Before any result is reported and before a ratchet may write: a scan that covered nothing is a
    # failure, not a clean tree. A missing tree is named, because that is the fix; a tree that exists
    # and holds no Kotlin file is named too, because that is the other half of the same silence.
    if missing:
        for gone in missing:
            print(f"ROOT {gone}: no such directory - the scan would cover nothing there")
        return 1
    if scanned == 0:
        print("SCAN 0 Kotlin file(s) under " + ", ".join(str(d) for d in scan_dirs(root))
              + " - a guard that read nothing is not a guard that found nothing")
        return 1

    if "--write-baseline" in argv:
        BASELINE.write_text(json.dumps(dict(sorted(counts.items())), indent=2) + "\n", encoding="utf-8")
        print(f"wrote {BASELINE.name}: {len(counts)} files, {total} sites")
        return 0

    baseline = load_baseline()
    problems = []

    for path, count in sorted(counts.items()):
        allowed = baseline.get(path)
        if allowed is None:
            problems.append(f"NEW  {path}: {count} utilization division(s), file is not in the baseline")
            for number, name, text in found[path]:
                problems.append(f"       {path}:{number}: {name} = {text[:110]}")
        elif count > allowed:
            problems.append(f"GREW {path}: {count} now, {allowed} in the baseline")
            for number, name, text in found[path]:
                problems.append(f"       {path}:{number}: {name} = {text[:110]}")

    for path, allowed in sorted(baseline.items()):
        count = counts.get(path, 0)
        if count < allowed:
            problems.append(
                f"FELL {path}: {count} now, {allowed} in the baseline - a repair landed, record it with --write-baseline"
            )

    if problems:
        print("Inline utilization divisions (rule: a val/var named *util* whose initializer divides):")
        for problem in problems:
            print(f"  {problem}")
        print(f"\n{total} site(s) in {len(counts)} file(s); the baseline can only shrink.")
        return 1

    print(f"Inline utilization divisions: {total} site(s) in {len(counts)} file(s) of {scanned} read, none new.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
