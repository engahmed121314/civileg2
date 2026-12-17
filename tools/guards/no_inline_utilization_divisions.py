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

The recorded count lives in utilization_division_baseline.json as a count per file,
and it is a CEILING, not an equality. The guard fails when a file not in the
baseline has a site, and when a file's count rises above its baseline. A file whose
count falls, or whose sites are all gone, PASSES and prints the burn-down.

It used to fail a fall as well, on the reasoning that a repair should be recorded.
That made the baseline a file every lane had to edit to remove one division, 38
files of it, so two lanes repairing at once collided on it - and it told the lane
that had just fixed a division to go and raise the number it was trying to empty. A
ceiling cannot collide that way, and it cannot be raised by accident: growth still
fails, and --write-baseline is the only way down.

Current master, measured by this guard: 90 sites in 40 files. Of those, 33 carry
an `else 2.0` fallback.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASELINE = Path(__file__).with_name("utilization_division_baseline.json")

SCAN_DIRS = [
    ROOT / "app" / "src" / "main" / "java" / "com" / "civileg" / "app" / "domain" / "calculations",
    ROOT / "core" / "calculations" / "src" / "main",
]

DECL = re.compile(r"\b(val|var)\s+([A-Za-z_]\w*)")
MAX_CONTINUATION = 6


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


def collect():
    found = {}
    for base in SCAN_DIRS:
        if not base.exists():
            continue
        for path in sorted(base.rglob("*.kt")):
            if "build" in path.parts:
                continue
            try:
                text = path.read_text(encoding="utf-8")
            except (UnicodeDecodeError, OSError):
                continue
            hits = sites_in_source(text)
            if hits:
                found[str(path.relative_to(ROOT))] = hits
    return found


def load_baseline():
    if not BASELINE.exists():
        return {}
    return json.loads(BASELINE.read_text(encoding="utf-8"))


def main(argv):
    found = collect()
    counts = {path: len(hits) for path, hits in found.items()}
    total = sum(counts.values())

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

    # A fall is not a failure. A repair that lands lowers the count and the guard
    # says so; nothing has to be edited for it to land.
    burned = sum(max(0, allowed - counts.get(path, 0)) for path, allowed in baseline.items())

    if problems:
        print("Inline utilization divisions (rule: a val/var named *util* whose initializer divides):")
        for problem in problems:
            print(f"  {problem}")
        print(f"\n{total} site(s) in {len(counts)} file(s), the ceiling allows {sum(baseline.values())} "
              f"in {len(baseline)} file(s).")
        return 1

    print(f"Inline utilization divisions: {total} site(s) in {len(counts)} file(s), none new; "
          f"ceiling allows {sum(baseline.values())} in {len(baseline)} file(s)"
          + (f"; {burned} burned down, ratchet the baseline when the batch lands." if burned else "."))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
